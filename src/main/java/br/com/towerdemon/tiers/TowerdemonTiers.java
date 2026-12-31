package br.com.towerdemon.tiers;

import com.google.gson.*;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;

public final class TowerdemonTiers extends JavaPlugin implements Listener {
    private static final Map<String,Integer> RANK = Map.ofEntries(
        Map.entry("HT1",10),Map.entry("LT1",9),Map.entry("HT2",8),Map.entry("LT2",7),
        Map.entry("HT3",6),Map.entry("LT3",5),Map.entry("HT4",4),Map.entry("LT4",3),
        Map.entry("HT5",2),Map.entry("LT5",1)
    );
    private static final Map<String,String> ICON = Map.of(
        "sword","⚔","nethpot","◆","crystal","✧","uhc","✦","smp","◈",
        "mace","☄","spearmace","⚔","axe","🪓"
    );
    private static final Map<String,String> SA_MODES = Map.ofEntries(
        Map.entry("SWORD","sword"),Map.entry("POT","nethpot"),Map.entry("NETHERITE_POT","nethpot"),
        Map.entry("CRYSTAL","crystal"),Map.entry("UHC","uhc"),Map.entry("SMP","smp"),
        Map.entry("MACE","mace"),Map.entry("AXE","axe")
    );
    private final Set<UUID> openMenus = ConcurrentHashMap.newKeySet();
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final Gson gson = new Gson();
    private final ExecutorService worker = Executors.newFixedThreadPool(3);
    private final Map<UUID,Long> lastLookup = new ConcurrentHashMap<>();

    @Override public void onEnable() {
        saveDefaultConfig();
        getServer().getPluginManager().registerEvents(this,this);
        Objects.requireNonNull(getCommand("tiers")).setExecutor((s,c,l,a)->{
            if(a.length>1)return false;
            OfflinePlayer t=a.length==1?Bukkit.getOfflinePlayer(a[0]):(s instanceof Player p?p:null);
            if(t==null){s.sendMessage("§cUso: /tiers [jogador]");return true;}
            showMenu(s,t);return true;
        });
        Objects.requireNonNull(getCommand("tierset")).setExecutor((s,c,l,a)->{
            if(!s.hasPermission("towerdemon.tiers.admin")){s.sendMessage("§cSem permissão.");return true;}
            if(a.length!=3){s.sendMessage("§cUso: /tierset <tier|clear> <modo> <jogador>");return true;}
            String tier=a[0].toUpperCase(Locale.ROOT),mode=a[1].toLowerCase(Locale.ROOT);
            if(!ICON.containsKey(mode)){s.sendMessage("§cModo inválido.");return true;}
            if(!tier.equals("CLEAR")&&!RANK.containsKey(tier)){s.sendMessage("§cTier inválido.");return true;}
            OfflinePlayer target=Bukkit.getOfflinePlayer(a[2]);
            String path="players."+target.getUniqueId()+"."+mode;
            getConfig().set(path,tier.equals("CLEAR")?null:tier);saveConfig();
            refreshTag(target.getUniqueId());s.sendMessage("§aTier atualizado para "+target.getName()+".");return true;
        });
        Bukkit.getOnlinePlayers().forEach(p->{updateTag(p);lookup(p);});
        getLogger().info("TowerdemonTiers ativado. Consulta SA PvP: "+getConfig().getBoolean("integrations.sapvp.enabled"));
    }

    @Override public void onDisable(){worker.shutdownNow();}

    private void lookup(Player player) {
        if(!getConfig().getBoolean("integrations.sapvp.enabled",true))return;
        UUID id=player.getUniqueId(); long now=System.currentTimeMillis();
        long previous=lastLookup.getOrDefault(id,0L);
        if(now-previous<getConfig().getLong("integrations.refresh-seconds",900)*1000L)return;
        lastLookup.put(id,now);
        String base=getConfig().getString("integrations.sapvp.base-url","https://www.sapvp.com/api");
        String url=base.replaceAll("/+$","")+"/players/search/nickname?name="+URLEncoder.encode(player.getName(),StandardCharsets.UTF_8);
        HttpRequest req=HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(10))
            .header("Accept","application/json").GET().build();
        worker.submit(()->{
            try {
                HttpResponse<String> response=http.send(req,HttpResponse.BodyHandlers.ofString());
                if(response.statusCode()!=200)throw new IllegalStateException("HTTP "+response.statusCode());
                JsonObject root=JsonParser.parseString(response.body()).getAsJsonObject();
                JsonArray rankings=root.has("rankings")&&root.get("rankings").isJsonArray()?root.getAsJsonArray("rankings"):new JsonArray();
                Map<String,String> found=new HashMap<>();
                for(JsonElement element:rankings){
                    JsonObject ranking=element.getAsJsonObject();
                    String list=ranking.has("tierList")?ranking.get("tierList").getAsString().toUpperCase(Locale.ROOT):"";
                    String mode=SA_MODES.get(list);
                    int value=ranking.has("tier")?ranking.get("tier").getAsInt():0;
                    String tier=switch(value){
                        case 1->"LT5";case 2->"HT5";case 3->"LT4";case 4->"HT4";
                        case 5->"LT3";case 6->"HT3";case 7->"LT2";case 8->"HT2";
                        case 9->"LT1";case 10->"HT1";default->"";
                    };
                    if(mode!=null&&!tier.isEmpty()&&!ranking.has("restricted")||mode!=null&&!tier.isEmpty()&&!ranking.get("restricted").getAsBoolean()){
                        String old=found.get(mode);
                        if(old==null||RANK.get(tier)>RANK.get(old))found.put(mode,tier);
                    }
                }
                Bukkit.getScheduler().runTask(this,()->{
                    if(!getConfig().getBoolean("integrations.sapvp.overwrite-manual",false)) {
                        for(var entry:found.entrySet()) if(getConfig().getString("players."+id+"."+entry.getKey())==null)
                            getConfig().set("players."+id+"."+entry.getKey(),entry.getValue());
                    } else found.forEach((mode,tier)->getConfig().set("players."+id+"."+mode,tier));
                    saveConfig();refreshTag(id);
                });
            } catch(Exception ex){getLogger().fine("SA PvP lookup para "+player.getName()+" falhou: "+ex.getMessage());}
        });
    }

    private void showMenu(org.bukkit.command.CommandSender sender,OfflinePlayer target){
        Inventory inv=Bukkit.createInventory(null,27,Component.text("Tiers de "+Objects.requireNonNullElse(target.getName(),"jogador")));
        ConfigurationSection sec=getConfig().getConfigurationSection("players."+target.getUniqueId());int slot=10;
        if(sec!=null)for(String mode:ICON.keySet()){
            String tier=sec.getString(mode);if(tier==null)continue;
            ItemStack item=new ItemStack(Material.NETHERITE_SWORD);ItemMeta meta=item.getItemMeta();
            meta.displayName(Component.text(tier+" "+ICON.get(mode)+" "+mode,NamedTextColor.GOLD));
            meta.lore(List.of(Component.text("Tier cadastrado / sincronizado",NamedTextColor.GRAY)));
            item.setItemMeta(meta);inv.setItem(slot++,item);if(slot>16)break;
        }
        if(slot==10){ItemStack empty=new ItemStack(Material.BARRIER);ItemMeta meta=empty.getItemMeta();
            meta.displayName(Component.text("Nenhum tier encontrado",NamedTextColor.RED));empty.setItemMeta(meta);inv.setItem(13,empty);}
        if(sender instanceof Player p){p.openInventory(inv);openMenus.add(p.getUniqueId());}
        else sender.sendMessage("§eTiers de "+target.getName()+": "+best(target.getUniqueId()));
    }
    private String best(UUID id){
        ConfigurationSection sec=getConfig().getConfigurationSection("players."+id);if(sec==null)return "";
        String result="";int max=0;
        for(String mode:ICON.keySet()){String tier=sec.getString(mode,"").toUpperCase(Locale.ROOT);
            int score=RANK.getOrDefault(tier,0);if(score>max){max=score;result=tier+" "+ICON.get(mode)+" "+mode;}}
        return result;
    }
    private void refreshTag(UUID id){Player p=Bukkit.getPlayer(id);if(p!=null)updateTag(p);}
    private void updateTag(Player p){
        String value=best(p.getUniqueId());Scoreboard board=p.getScoreboard();
        String id="td"+p.getUniqueId().toString().replace("-","").substring(0,14);
        Team team=board.getTeam(id);if(team==null)team=board.registerNewTeam(id);
        team.addEntry(p.getName());team.prefix(value.isEmpty()?Component.empty():Component.text("["+value+"] ",NamedTextColor.GOLD));
    }
    @EventHandler public void onJoin(PlayerJoinEvent e){updateTag(e.getPlayer());lookup(e.getPlayer());}
    @EventHandler public void onClick(InventoryClickEvent e){if(e.getWhoClicked() instanceof Player p&&openMenus.contains(p.getUniqueId()))e.setCancelled(true);}
    @EventHandler public void onClose(org.bukkit.event.inventory.InventoryCloseEvent e){if(e.getPlayer() instanceof Player p)openMenus.remove(p.getUniqueId());}
}