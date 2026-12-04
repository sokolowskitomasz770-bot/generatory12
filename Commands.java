package pl.generatory;

import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class Commands implements CommandExecutor, TabCompleter {

    private static final List<String> SUB = Arrays.asList("wand", "typ", "postaw", "usunregion", "utworz",
            "usun", "edytuj", "lista", "reload");
    private static final List<String> OPTS = Arrays.asList("nazwa", "blok", "zastepczy", "drop", "ilosc", "czas",
            "cena", "sprzedaz");

    private final GeneratoryPlugin pl;
    private final Listeners ui;

    public Commands(GeneratoryPlugin pl, Listeners ui) {
        this.pl = pl;
        this.ui = ui;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] a) {
        if (!(sender instanceof Player)) { sender.sendMessage("Tylko dla graczy."); return true; }
        Player p = (Player) sender;

        if (cmd.getName().equalsIgnoreCase("ustawienia")) {
            ui.openSettings(p);
            return true;
        }

        if (!p.hasPermission("generatory.admin")) { p.sendMessage("§cBrak uprawnień."); return true; }
        if (a.length == 0) { ui.openAdmin(p); return true; }

        switch (a[0].toLowerCase()) {
            case "wand":
                p.getInventory().addItem(pl.wand());
                p.sendMessage("§aOtrzymano różdżkę. LPM = punkt 1, PPM = punkt 2 (od razu stawia generatory).");
                break;

            case "typ": {
                if (a.length < 2 || !pl.types.containsKey(a[1].toLowerCase())) { p.sendMessage("§cUżycie: /ageneratory typ <id>"); break; }
                pl.sel(p).type = a[1].toLowerCase();
                p.sendMessage("§aWybrano typ: " + GeneratoryPlugin.color(pl.types.get(a[1].toLowerCase()).name));
                break;
            }

            case "postaw":
                pl.doFill(p, pl.sel(p));
                break;

            case "usunregion": {
                Selection s = pl.sel(p);
                if (!s.complete()) { p.sendMessage("§cNajpierw zaznacz region różdżką."); break; }
                p.sendMessage("§aUsunięto generatorów: §e" + pl.clear(s));
                break;
            }

            case "utworz": {
                if (a.length < 4) { p.sendMessage("§cUżycie: /ageneratory utworz <id> <blok> <drop>"); break; }
                String id = a[1].toLowerCase();
                Material block = Material.matchMaterial(a[2]);
                Material drop = Material.matchMaterial(a[3]);
                if (pl.types.containsKey(id)) { p.sendMessage("§cTaki typ już istnieje."); break; }
                if (block == null || !block.isBlock() || drop == null || !drop.isItem()) {
                    p.sendMessage("§cNieprawidłowy blok lub drop (np. COAL_ORE COAL)."); break;
                }
                Gen g = new Gen(id);
                g.block = block;
                g.drop = drop;
                pl.types.put(id, g);
                pl.saveTypes();
                p.sendMessage("§aUtworzono typ §e" + id + "§a. Dostosuj: /ageneratory edytuj " + id + " <opcja> <wartość>");
                break;
            }

            case "usun": {
                if (a.length < 2 || !pl.types.containsKey(a[1].toLowerCase())) { p.sendMessage("§cUżycie: /ageneratory usun <id>"); break; }
                int n = pl.removeType(a[1].toLowerCase());
                p.sendMessage("§aUsunięto typ wraz z §e" + n + " §apostawionymi generatorami.");
                break;
            }

            case "edytuj":
                edit(p, a);
                break;

            case "lista":
                if (pl.types.isEmpty()) p.sendMessage("§7Brak typów.");
                for (Gen g : pl.types.values())
                    p.sendMessage("§e" + g.id + " §7- " + GeneratoryPlugin.color(g.name) + " §7| " + g.block + " -> " + g.amount + "x "
                            + g.drop + " | " + g.respawn + "s | " + g.price + "$ | sprzedaż: " + g.sellable);
                break;

            case "reload":
                pl.reloadConfig();
                pl.loadTypes();
                pl.restoreBlocks();
                p.sendMessage("§aPrzeładowano konfigurację.");
                break;

            default:
                p.sendMessage("§e/ageneratory §7[wand|typ|postaw|usunregion|utworz|usun|edytuj|lista|reload]");
        }
        return true;
    }

    private void edit(Player p, String[] a) {
        if (a.length < 4) {
            p.sendMessage("§cUżycie: /ageneratory edytuj <id> <opcja> <wartość>");
            p.sendMessage("§7Opcje: nazwa, blok, zastepczy, drop, ilosc, czas, cena, sprzedaz");
            return;
        }
        Gen g = pl.types.get(a[1].toLowerCase());
        if (g == null) { p.sendMessage("§cNie ma takiego typu."); return; }
        String opt = a[2].toLowerCase();
        String val = a[3];
        try {
            switch (opt) {
                case "nazwa":
                    g.name = String.join(" ", Arrays.copyOfRange(a, 3, a.length));
                    break;
                case "blok": {
                    Material m = Material.matchMaterial(val);
                    if (m == null || !m.isBlock()) { p.sendMessage("§cTo nie jest blok."); return; }
                    g.block = m;
                    pl.refreshType(g);
                    break;
                }
                case "zastepczy": {
                    Material m = Material.matchMaterial(val);
                    if (m == null || !m.isBlock()) { p.sendMessage("§cTo nie jest blok."); return; }
                    g.placeholder = m;
                    break;
                }
                case "drop": {
                    Material m = Material.matchMaterial(val);
                    if (m == null || !m.isItem()) { p.sendMessage("§cTo nie jest przedmiot."); return; }
                    g.drop = m;
                    break;
                }
                case "ilosc":
                    g.amount = Math.max(1, Integer.parseInt(val));
                    break;
                case "czas":
                    g.respawn = Math.max(1, Integer.parseInt(val));
                    break;
                case "cena":
                    g.price = Math.max(0, Double.parseDouble(val.replace(',', '.')));
                    break;
                case "sprzedaz":
                    g.sellable = Boolean.parseBoolean(val) || val.equalsIgnoreCase("tak");
                    break;
                default:
                    p.sendMessage("§cNieznana opcja. Dostępne: " + String.join(", ", OPTS));
                    return;
            }
        } catch (NumberFormatException ex) {
            p.sendMessage("§cPodaj poprawną liczbę.");
            return;
        }
        pl.saveTypes();
        p.sendMessage("§aZapisano: §e" + g.id + " §7-> §f" + opt + " = " + val);
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command cmd, String label, String[] a) {
        List<String> out = new ArrayList<>();
        if (!cmd.getName().equalsIgnoreCase("ageneratory")) return out;
        if (a.length == 1) {
            for (String x : SUB) if (x.startsWith(a[0].toLowerCase())) out.add(x);
        } else if (a.length == 2 && Arrays.asList("typ", "usun", "edytuj").contains(a[0].toLowerCase())) {
            for (String id : pl.types.keySet()) if (id.startsWith(a[1].toLowerCase())) out.add(id);
        } else if (a.length == 3 && a[0].equalsIgnoreCase("edytuj")) {
            for (String x : OPTS) if (x.startsWith(a[2].toLowerCase())) out.add(x);
        } else if (a.length == 4 && a[0].equalsIgnoreCase("edytuj") && a[2].equalsIgnoreCase("sprzedaz")) {
            out.addAll(Arrays.asList("true", "false"));
        }
        return out;
    }
}
