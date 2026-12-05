package rafasconquest.client;

import org.junit.jupiter.api.Test;
import rafasconquest.core.StreetWalks;

import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClientTownsfolkTest {
    @Test
    void walksOutStopsWalksBackStops() {
        ClientTownsfolk.Trip t = new ClientTownsfolk.Trip(new double[]{0, 10}, new double[]{0, 0}, new double[]{0, 10}, 1, 0, 5, 5);
        assertEquals(0, ClientTownsfolk.along(t, 0), 1e-9);
        assertEquals(4, ClientTownsfolk.along(t, 4), 1e-9);
        assertTrue(Double.isNaN(ClientTownsfolk.along(t, 12))); // stopped at the destination
        assertEquals(10, ClientTownsfolk.stoppedAt(t, 12), 1e-9);
        assertEquals(-8, ClientTownsfolk.along(t, 17), 1e-9); // walking back
        assertTrue(Double.isNaN(ClientTownsfolk.along(t, 27))); // stopped at home
        assertEquals(0, ClientTownsfolk.stoppedAt(t, 27), 1e-9);
        assertEquals(3, ClientTownsfolk.along(t, 33), 1e-9);
    }

    @Test
    void routesIntoAStreetItRunsInto() {
        // A side street ending at an avenue's middle: folk from it reach the avenue's far ends.
        List<StreetWalks.Walk> walks = List.of(new StreetWalks.Walk(0, 0, 40, 0, true), new StreetWalks.Walk(20, 2, 20, 30, false));
        ClientTownsfolk.Streets streets = new ClientTownsfolk.Streets(walks);
        boolean reached = false;
        for (int seed = 0; seed < 50; seed++) {
            ClientTownsfolk.Trip trip = streets.trip(1, new Random(seed), 0.05);
            double ex = trip.xs()[trip.xs().length - 1];
            reached |= trip.zs()[trip.zs().length - 1] == 0 && (ex == 0 || ex == 40);
        }
        assertTrue(reached);
    }
}
