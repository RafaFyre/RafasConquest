package rafasconquest.content;

import net.minecraft.core.Direction;
import rafasconquest.style.ShipHulls;

import java.util.List;

/** ShipPartItem's shapes, for tests in other packages. */
public final class ShipPartItemTestAccess {
    private ShipPartItemTestAccess() {
    }

    public static List<ShipHulls.Part> missile(Direction facing) {
        return ShipPartItem.missile(facing);
    }

    public static List<ShipHulls.Part> jet(Direction facing) {
        return ShipPartItem.jet(facing);
    }
}
