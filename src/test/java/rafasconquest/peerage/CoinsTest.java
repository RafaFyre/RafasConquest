package rafasconquest.peerage;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CoinsTest {
    @Test
    void describesCopperAsGold() {
        assertEquals("0.00 gold", Coins.describe(0));
        assertEquals("12.05 gold", Coins.describe(1205));
        assertEquals("-0.50 gold", Coins.describe(-50));
        assertEquals("-3.25 gold", Coins.describe(-325));
    }
}
