package pl.generatory;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class Listeners implements Listener {

    private final GeneratoryPlugin pl;

    public Listeners(GeneratoryPlugin pl) {
        this.pl = pl;
    }

    /** Holder do rozpoznawania naszych GUI. */
    public static class Holder implements InventoryHolder {
        final boolean admin;
        Inventory inv;
        Holder(boolean admin) { this.admin = admin; }
        @Override public Inventory getInventory() { return inv; }
    }

    // ------------------------------------------------------------ łamanie generatora

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onBreak(BlockBreakEvent e) {
        final Block b = e.getBlock();
        final String k = pl.key(b);
        final String id = pl.placed.get(k);
        if (id == null) return;

        Player p = e.getPlayer();
        // admin w trybie kreatywnym może normalnie usunąć generator
        if (p.getGameMode() == GameMode.CREATIVE && p.hasPermission("generatory.admin")) {
            pl.placed.remove(k);
            pl.saveData();
            p.sendMessage("§eUsunięto generator z tego miejsca.");
            return;
        }

        e.setCancelled(true);
        final Gen g = pl.types.get(id);
        if (g == null) { pl.placed.remove(k); b.setType(Material.AIR); return; }
        if (b.getType() != g.block) return; // w trakcie odnowy

        b.setType(g.placeholder, false);
        pl.give(p, g, b);

        Bukkit.getScheduler().runTaskLater(pl, () -> {
            if (id.equals(pl.placed.get(k))) b.setType(g.block, false);
        }, Math.max(1, g.respawn) * 20L);
    }

    @EventHandler(ignoreCancelled = true)
    public void onExplode(EntityExplodeEvent e) {
        e.blockList().removeIf(b -> pl.placed.containsKey(pl.key(b)));
    }

    @EventHandler(ignoreCancelled = true)
    public void onExplode(BlockExplodeEvent e) {
        e.blockList().removeIf(b -> pl.placed.containsKey(pl.key(b)));
    }

    // ------------------------------------------------------------ różdżka

    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        Action a = e.getAction();
        if (a != Action.LEFT_CLICK_BLOCK && a != Action.RIGHT_CLICK_BLOCK) return;
        Player p = e.getPlayer();
        if (!pl.isWand(p.getInventory().getItemInMainHand())) return;
        e.setCancelled(true);
        if (!p.hasPermission("generatory.admin")) return;

        Selection s = pl.sel(p);
        Location loc = e.getClickedBlock().getLocation();
        String pos = loc.getBlockX() + ", " + loc.getBlockY() + ", " + loc.getBlockZ();
        if (a == Action.LEFT_CLICK_BLOCK) {
            s.p1 = loc;
            p.sendMessage("§aPunkt 1: §e" + pos);
        } else {
            s.p2 = loc;
            p.sendMessage("§aPunkt 2: §e" + pos);
            if (s.complete() && pl.getConfig().getBoolean("auto-fill", true)) pl.doFill(p, s);
        }
    }

    // ------------------------------------------------------------ GUI

    public void openAdmin(Player p) {
        Holder h = new Holder(true);
        int size = Math.min(54, Math.max(9, ((pl.types.size() + 8) / 9) * 9));
        h.inv = Bukkit.createInventory(h, size, "§8Generatory - wybierz typ");
        fillAdmin(h.inv, p);
        p.openInventory(h.inv);
    }

    private void fillAdmin(Inventory inv, Player p) {
        inv.clear();
        String active = pl.sel(p).type;
        int i = 0;
        for (Gen g : pl.types.values()) {
            if (i >= inv.getSize()) break;
            Material icon = g.block.isItem() ? g.block : Material.STONE;
            ItemStack it = new ItemStack(icon);
            ItemMeta m = it.getItemMeta();
            m.setDisplayName(GeneratoryPlugin.color(g.name) + " §7(" + g.id + ")");
            List<String> lore = new ArrayList<>();
            lore.add("§7Blok: §f" + g.block.name());
            lore.add("§7Drop: §f" + g.amount + "x " + g.drop.name());
            lore.add("§7Odnowa: §f" + g.respawn + "s");
            lore.add("§7Cena: §f" + g.price + "$ §7Sprzedaż: " + (g.sellable ? "§atak" : "§cnie"));
            lore.add("");
            lore.add(g.id.equals(active) ? "§a► WYBRANY do różdżki" : "§eKliknij, aby wybrać do różdżki");
            lore.add("§8Edycja: /ageneratory edytuj " + g.id + " <opcja> <wartość>");
            m.setLore(lore);
            it.setItemMeta(m);
            inv.setItem(i++, it);
        }
    }

    public void openSettings(Player p) {
        Holder h = new Holder(false);
        h.inv = Bukkit.createInventory(h, 27, "§8Ustawienia generatorów");
        fillSettings(h.inv, p);
        p.openInventory(h.inv);
    }

    private void fillSettings(Inventory inv, Player p) {
        PlayerSettings s = pl.settings(p);
        boolean vault = pl.econ != null;
        inv.setItem(11, toggle(Material.HOPPER, "Auto-zbieranie do EQ", s.autopickup,
                "§7Drop z generatora trafia od razu do ekwipunku."));
        inv.setItem(12, toggle(Material.EMERALD, "Auto-sprzedaż", s.autosell,
                vault ? "§7Drop jest od razu sprzedawany." : "§cBrak Vault/ekonomii na serwerze."));
        inv.setItem(13, toggle(Material.CHEST, "Sprzedaj gdy EQ pełne", s.sellFull,
                vault ? "§7Nadmiar sprzedaje się, gdy nie mieści się w EQ." : "§cBrak Vault/ekonomii na serwerze."));
        inv.setItem(14, toggle(Material.PAPER, "Komunikaty (actionbar)", s.messages,
                "§7Pokazuje zarobek i ostrzeżenia."));
        inv.setItem(15, toggle(Material.NOTE_BLOCK, "Dźwięki", s.sounds,
                "§7Dźwięk przy zbieraniu i sprzedaży."));
    }

    private ItemStack toggle(Material icon, String name, boolean on, String desc) {
        ItemStack it = new ItemStack(icon);
        ItemMeta m = it.getItemMeta();
        m.setDisplayName((on ? "§a" : "§c") + name);
        m.setLore(Arrays.asList(desc, "", "§7Stan: " + (on ? "§aWŁĄCZONE" : "§cWYŁĄCZONE"), "§eKliknij, aby przełączyć"));
        it.setItemMeta(m);
        return it;
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof Holder)) return;
        e.setCancelled(true);
        if (e.getClickedInventory() == null || e.getClickedInventory() != e.getInventory()) return;
        Player p = (Player) e.getWhoClicked();
        Holder h = (Holder) e.getInventory().getHolder();
        int slot = e.getSlot();

        if (h.admin) {
            if (!p.hasPermission("generatory.admin")) return;
            List<Gen> list = new ArrayList<>(pl.types.values());
            if (slot < 0 || slot >= list.size()) return;
            Gen g = list.get(slot);
            pl.sel(p).type = g.id;
            p.sendMessage("§aWybrano typ: " + GeneratoryPlugin.color(g.name));
            fillAdmin(e.getInventory(), p);
        } else {
            PlayerSettings s = pl.settings(p);
            switch (slot) {
                case 11: s.autopickup = !s.autopickup; break;
                case 12: s.autosell = !s.autosell; break;
                case 13: s.sellFull = !s.sellFull; break;
                case 14: s.messages = !s.messages; break;
                case 15: s.sounds = !s.sounds; break;
                default: return;
            }
            pl.saveSettings(p);
            fillSettings(e.getInventory(), p);
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getInventory().getHolder() instanceof Holder) e.setCancelled(true);
    }
}
