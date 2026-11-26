package rafasconquest.client;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class FarSmokeTest {
    @Test
    void aPuffsColourGoesFromArgbToTheShadersRgba() {
        assertEquals(0x11223344, FarSmoke.rgba(0x44112233, 0x00000000, 0)); // a r g b in, r g b a out
        assertEquals(0x00000000, FarSmoke.rgba(0x44112233, 0x00000000, 1));
        assertEquals(0x80808080, FarSmoke.rgba(0x00000000, 0xFFFFFFFF, 0.5F) & 0xFEFEFEFE);
    }
}
