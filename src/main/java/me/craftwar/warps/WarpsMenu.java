package me.craftwar.warps;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.*;

public class WarpsMenu extends JavaPlugin implements Listener {

    private static final class Menu implements InventoryHolder {
        final boolean edit;
        int selected = -1;
        Inventory inv;
        Menu(boolean edit) { this.edit = edit; }
        @Override public Inventory getInventory() { return inv; }
    }

    @Override public void onEnable() {
        saveDefaultConfig();
        getServer().getPluginManager().registerEvents(this, this);
    }

    private static Component color(String s) {
        return LegacyComponentSerializer.builder().character('&').hexColors().build()
                .deserialize(s).decoration(TextDecoration.ITALIC, false);
    }

    private List<String> warps() {
        List<String> list = new ArrayList<>();
        File[] files = new File(getDataFolder().getParentFile(), "Essentials/warps").listFiles();
        if (files != null) for (File f : files) {
            if (!f.getName().endsWith(".yml")) continue;
            String base = f.getName().substring(0, f.getName().length() - 4);
            list.add(YamlConfiguration.loadConfiguration(f).getString("name", base));
        }
        list.sort(String.CASE_INSENSITIVE_ORDER);
        return list;
    }

    private ItemStack item(Material m, String name, String... lore) {
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(color(name));
        meta.lore(Arrays.stream(lore).map(WarpsMenu::color).toList());
        it.setItemMeta(meta);
        return it;
    }

    private int size() {
        return Math.max(1, Math.min(6, getConfig().getInt("filas", 6))) * 9;
    }

    private String warpAt(int slot) { return getConfig().getString("slots." + slot + ".warp"); }

    /* Coloca los warps nuevos en huecos libres y el borde la primera vez */
    private void sync(List<String> existing) {
        int size = size();
        if (!getConfig().getBoolean("decorado")) {
            for (int i = 0; i < size; i++) {
                boolean border = i < 9 || i >= size - 9 || i % 9 == 0 || i % 9 == 8;
                if (border) getConfig().set("slots." + i + ".item", item(
                        i % 2 == 0 ? Material.PURPLE_STAINED_GLASS_PANE : Material.MAGENTA_STAINED_GLASS_PANE, " "));
            }
            getConfig().set("decorado", true);
        }
        Set<String> placed = new HashSet<>();
        for (int i = 0; i < 54; i++) if (warpAt(i) != null) {
            if (!existing.contains(warpAt(i))) getConfig().set("slots." + i, null);
            else placed.add(warpAt(i));
        }
        for (String w : existing) {
            if (placed.contains(w)) continue;
            for (int i = 0; i < size; i++) {
                if (getConfig().contains("slots." + i)) continue;
                getConfig().set("slots." + i + ".warp", w);
                getConfig().set("slots." + i + ".item", item(Material.ENDER_PEARL,
                        "&d&l" + w, "&7Viaja a &f" + w, "", "&e▶ Clic para teletransportarte"));
                break;
            }
        }
        saveConfig();
    }

    private void render(Menu menu) {
        for (int i = 0; i < menu.inv.getSize(); i++) {
            ItemStack it = getConfig().getItemStack("slots." + i + ".item");
            if (i == menu.selected) it = item(Material.LIME_STAINED_GLASS_PANE, "&aSeleccionado",
                    "&7Clic en otro hueco: mover", "&7Clic en un ítem tuyo: usar de icono", "&7Tecla Q: borrar/reiniciar");
            menu.inv.setItem(i, it);
        }
    }

    private void open(Player p, boolean edit) {
        sync(warps());
        Menu menu = new Menu(edit);
        String title = getConfig().getString("titulo", "&5&l✦ WARPS ✦");
        menu.inv = Bukkit.createInventory(menu, size(), color(edit ? "&c[Editar] " + title : title));
        render(menu);
        p.openInventory(menu.inv);
        p.playSound(p.getLocation(), Sound.BLOCK_ENDER_CHEST_OPEN, 0.6f, 1.2f);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCommandUse(PlayerCommandPreprocessEvent e) {
        String msg = e.getMessage().trim().toLowerCase(Locale.ROOT);
        if (!msg.equals("/warps") && !msg.equals("/warp")) return;
        e.setCancelled(true);
        open(e.getPlayer(), false);
    }

    @EventHandler public void onDrag(InventoryDragEvent e) {
        if (e.getInventory().getHolder() instanceof Menu) e.setCancelled(true);
    }

    @EventHandler public void onClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof Menu menu)) return;
        e.setCancelled(true);
        Player p = (Player) e.getWhoClicked();
        int slot = e.getRawSlot();
        if (slot < 0) return;
        boolean top = slot < menu.inv.getSize();

        if (!menu.edit) {
            String warp = top ? warpAt(slot) : null;
            if (warp == null) return;
            p.closeInventory();
            p.playSound(p.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 0.7f, 1f);
            p.performCommand("essentials:warp " + warp);
            return;
        }
        if (!p.hasPermission("warpsmenu.admin")) return;

        if (!top) {
            ItemStack chosen = e.getCurrentItem();
            if (menu.selected < 0 || chosen == null || chosen.getType().isAir()) return;
            ItemStack icon = chosen.asOne();
            ItemStack old = getConfig().getItemStack("slots." + menu.selected + ".item");
            if (warpAt(menu.selected) != null && old != null) copyText(old, icon);
            getConfig().set("slots." + menu.selected + ".item", icon);
            menu.selected = -1;
        } else if (e.getClick() == ClickType.DROP) {
            getConfig().set("slots." + slot, null);
            menu.selected = -1;
            sync(warps());
        } else if (menu.selected < 0) {
            menu.selected = slot;
        } else {
            swap(menu.selected, slot);
            menu.selected = -1;
        }
        saveConfig();
        render(menu);
    }

    private void swap(int a, int b) {
        Map<String, Object> first = values(a), second = values(b);
        put(a, second);
        put(b, first);
    }

    private Map<String, Object> values(int slot) {
        ConfigurationSection s = getConfig().getConfigurationSection("slots." + slot);
        return s == null ? null : new HashMap<>(s.getValues(false));
    }

    private void put(int slot, Map<String, Object> v) {
        getConfig().set("slots." + slot, null);
        if (v != null) v.forEach((k, x) -> getConfig().set("slots." + slot + "." + k, x));
    }

    private void copyText(ItemStack from, ItemStack to) {
        ItemMeta a = from.getItemMeta(), b = to.getItemMeta();
        b.displayName(a.displayName());
        b.lore(a.lore());
        to.setItemMeta(b);
    }

    @Override public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player p)) return true;
        String sub = args.length > 0 ? args[0].toLowerCase(Locale.ROOT) : "";
        String rest = args.length > 2 ? String.join(" ", Arrays.copyOfRange(args, 2, args.length)) : "";
        if (sub.equals("editar")) { open(p, true); return true; }
        if (sub.equals("titulo") && args.length > 1) {
            getConfig().set("titulo", String.join(" ", Arrays.copyOfRange(args, 1, args.length)));
        } else if (sub.equals("filas") && args.length > 1 && args[1].matches("[1-6]")) {
            getConfig().set("filas", Integer.parseInt(args[1]));
        } else if (List.of("nombre", "lore", "cabeza").contains(sub) && !rest.isEmpty()) {
            sync(warps());
            int slot = -1;
            for (int i = 0; i < 54; i++) if (args[1].equalsIgnoreCase(warpAt(i))) slot = i;
            if (slot < 0) { p.sendMessage(color("&cEse warp no está en el menú.")); return true; }
            ItemStack it = getConfig().getItemStack("slots." + slot + ".item");
            if (sub.equals("cabeza")) {
                ItemStack head = new ItemStack(Material.PLAYER_HEAD);
                SkullMeta meta = (SkullMeta) head.getItemMeta();
                if (rest.length() > 16) {
                    PlayerProfile profile = Bukkit.createProfile(UUID.randomUUID());
                    profile.setProperty(new ProfileProperty("textures", rest));
                    meta.setPlayerProfile(profile);
                } else {
                    meta.setOwningPlayer(Bukkit.getOfflinePlayer(rest));
                }
                head.setItemMeta(meta);
                copyText(it, head);
                it = head;
            } else {
                ItemMeta meta = it.getItemMeta();
                if (sub.equals("nombre")) meta.displayName(color(rest));
                else meta.lore(Arrays.stream(rest.split("\\|")).map(WarpsMenu::color).toList());
                it.setItemMeta(meta);
            }
            getConfig().set("slots." + slot + ".item", it);
        } else {
            p.sendMessage(color("&d/wm editar &7| &d/wm titulo <texto> &7| &d/wm filas <1-6>"));
            p.sendMessage(color("&d/wm nombre|lore|cabeza <warp> <valor> &7(lore: usa | para otra línea)"));
            return true;
        }
        saveConfig();
        p.sendMessage(color("&aMenú actualizado."));
        return true;
    }
}
