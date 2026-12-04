package pl.generatory;

import org.bukkit.Location;

/** Zaznaczenie admina (różdżka) + wybrany typ generatora. */
public class Selection {
    public Location p1, p2;
    public String type;

    public boolean complete() {
        return p1 != null && p2 != null && p1.getWorld() != null && p1.getWorld().equals(p2.getWorld());
    }
}
