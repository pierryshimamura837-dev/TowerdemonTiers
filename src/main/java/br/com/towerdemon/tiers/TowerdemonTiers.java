package br.com.towerdemon.tiers;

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
import java.util.*;

public final class TowerdemonTiers extends JavaPlugin implements Listener {
  private static final Map<String,Integer> RANK=Map.of("LT1",6,"HT1",5,"LT2",4,"HT2",3,"LT3",2,"HT3",1);
  private static final Map<String,String> ICON=Map.of("sword","⚔","nethpot","◆","crystal","✧","uhc","✦","smp","◈","mace","☄","spearmace","⚔");
  private final Set<UUID> openMenus=new HashSet<>();
  @Override public void onEnable(){saveDefaultConfig();getServer().getPluginManager().registerEvents(this,this);
    Objects.requireNonNull(getCommand("tiers")).setExecutor((s,c,l,a)->{if(a.length>1)return false;OfflinePlayer t=a.length==1?Bukkit.getOfflinePlayer(a[0]):(s instanceof Player p?p:null);if(t==null){s.sendMessage("§cUso: /tiers [player]");return true;}showMenu(s,t);return true;});
    Objects.requireNonNull(getCommand("tierset")).setExecutor((s,c,l,a)->{if(!s.hasPermission("towerdemon.tiers.admin")){s.sendMessage("§cSem permissão.");return true;}if(a.length!=3){s.sendMessage("§cUso: /tierset <lt1|ht1|lt2|ht2|lt3|ht3|clear> <modo> <player>");return true;}String tier=a[0].toUpperCase(Locale.ROOT),mode=a[1].toLowerCase(Locale.ROOT);if(!ICON.containsKey(mode)){s.sendMessage("§cModo inválido: "+String.join(", ",ICON.keySet()));return true;}if(!tier.equals("CLEAR")&&!RANK.containsKey(tier)){s.sendMessage("§cTier inválido.");return true;}OfflinePlayer target=Bukkit.getOfflinePlayer(a[2]);String path="players."+target.getUniqueId()+"."+mode;getConfig().set(path,tier.equals("CLEAR")?null:tier);saveConfig();refreshTags();s.sendMessage("§aTier atualizado para "+target.getName()+".");return true;});
    Bukkit.getOnlinePlayers().forEach(this::updateTag);
  }
  private void showMenu(org.bukkit.command.CommandSender sender,OfflinePlayer target){Inventory inv=Bukkit.createInventory(null,27,Component.text("Tiers de "+Objects.requireNonNullElse(target.getName(),"jogador")));ConfigurationSection sec=getConfig().getConfigurationSection("players."+target.getUniqueId());int slot=10;if(sec!=null)for(String mode:ICON.keySet()){String tier=sec.getString(mode);if(tier==null)continue;ItemStack item=new ItemStack(Material.NETHERITE_SWORD);ItemMeta meta=item.getItemMeta();meta.displayName(Component.text(tier+" "+ICON.get(mode)+" "+mode,NamedTextColor.GOLD));meta.lore(List.of(Component.text("Tier cadastrado",NamedTextColor.GRAY)));item.setItemMeta(meta);inv.setItem(slot++,item);if(slot>16)break;}if(slot==10){ItemStack empty=new ItemStack(Material.BARRIER);ItemMeta meta=empty.getItemMeta();meta.displayName(Component.text("Nenhum tier cadastrado",NamedTextColor.RED));empty.setItemMeta(meta);inv.setItem(13,empty);}if(sender instanceof Player p){p.openInventory(inv);openMenus.add(p.getUniqueId());}else sender.sendMessage("§eTiers de "+target.getName()+": "+best(target.getUniqueId()));}
  private String best(UUID id){ConfigurationSection sec=getConfig().getConfigurationSection("players."+id);if(sec==null)return "";String result="";int max=0;for(String mode:ICON.keySet()){String tier=sec.getString(mode,"").toUpperCase(Locale.ROOT);int score=RANK.getOrDefault(tier,0);if(score>max){max=score;result=tier+" "+ICON.get(mode)+" "+mode;}}return result;}
  private void refreshTags(){Bukkit.getOnlinePlayers().forEach(this::updateTag);}
  private void updateTag(Player p){String value=best(p.getUniqueId());Scoreboard board=p.getScoreboard();String id="td"+p.getUniqueId().toString().replace("-","").substring(0,14);Team team=board.getTeam(id);if(team==null)team=board.registerNewTeam(id);team.addEntry(p.getName());team.prefix(value.isEmpty()?Component.empty():Component.text("["+value+"] ",NamedTextColor.GOLD));}
  @EventHandler public void onJoin(PlayerJoinEvent e){Bukkit.getScheduler().runTask(this,()->updateTag(e.getPlayer()));}
  @EventHandler public void onClick(InventoryClickEvent e){if(e.getWhoClicked() instanceof Player p&&openMenus.contains(p.getUniqueId()))e.setCancelled(true);}
}
