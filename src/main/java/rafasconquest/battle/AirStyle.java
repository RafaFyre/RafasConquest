package rafasconquest.battle;

/**
 * How a nation's admirals fight in the air (the user's, 2026-11-29), each a tech to research: Line combat (Steam age)
 * flies flat battle lines, one side {@code SIDE_LIFT} over the other and every other ship a little higher, each ship
 * in the wake of the one ahead and turning as a sea ship turns; Thruster combat (Levitite age) deploys in height
 * shelves and flies free in 3D. Once research works, the ruler picks which of the researched ones their admirals emulate.
 */
public enum AirStyle {
    LINE("Line combat", "line_combat"),
    THRUSTER("Thruster combat", "thruster_combat");

    private final String title, tech;

    AirStyle(String title, String tech) {
        this.title = title;
        this.tech = tech;
    }

    public String title() {
        return title;
    }

    /** Its tech's id in the tech tree (techs/steam.toml, techs/levitite.toml). */
    public String tech() {
        return tech;
    }

    /**
     * A fleet's style: Thruster combat if any of its airships has a levitite hull, else Line combat. shortcut: by its
     * ships until research works; then the ruler's pick among the styles their nation has researched.
     */
    public static AirStyle of(Iterable<FieldBlock> fleet) {
        for (FieldBlock b : fleet) {
            AirCard card = FieldBattle.airship(b) && b.hull() != null ? AirCard.byId(b.hull().id) : null;
            if (card != null && card.levitite()) {
                return THRUSTER;
            }
        }
        return LINE;
    }
}
