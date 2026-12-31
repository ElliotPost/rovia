package dev.rovia.core;

/** Every part that can go on a mech. Stats that don't apply to a slot are zero. */
public final class MechParts {
    /** The pilot's camera and aim sit this far above the mech's eyes, to see over its shoulders. */
    public static final double AIM_HEIGHT = 0.8;

    public static final int HEAD = 0;
    public static final int CORE = 1;
    public static final int LEFT_ARM = 2;
    public static final int RIGHT_ARM = 3;
    public static final int LEGS = 4;
    public static final int SYSTEM = 5;
    public static final int PAINT = 6;
    public static final int SLOTS = 7;
    public static final String[] SLOT_NAMES = {"Head", "Core", "Left arm", "Right arm", "Legs", "System", "Paint"};

    /** Cost is in scrap; hp is the part's armour. */
    public record Part(String name, int cost, int hp, float damage, int cooldown, double range, double speed,
                       String note) {}

    private static final Part[] HEADS = {
        armour("Scout Visor", 0, 30, "Standard sensors"),
        armour("Bastion Helm", 60, 55, "Thick plating"),
        armour("Spire Crest", 120, 45, "Marks enemies through walls")};
    private static final Part[] CORES = {
        new Part("Vector Frame", 0, 120, 0, 0, 0, 0, "Balanced"),
        new Part("Wisp Frame", 80, 90, 0, 0, 0, 0.15, "Light and quick"),
        new Part("Anvil Reactor", 150, 190, 0, 0, 0, -0.1, "Huge and tough")};
    private static final Part[] ARMS = {
        new Part("Piston Fist", 0, 45, 9, 10, 4.5, 0, "Fast knockback"),
        new Part("Arc Blade", 70, 40, 13, 15, 5.0, 0, "Hits hardest up close"),
        new Part("Rail Cannon", 110, 40, 10, 32, 32, 0, "Long range"),
        new Part("Ripper Claw", 160, 50, 7, 13, 4.5, 0, "Tears arms off sooner")};
    private static final Part[] LEG_SETS = {
        new Part("Strider Legs", 0, 90, 0, 0, 0, 0.15, "Balanced"),
        new Part("Dash Pistons", 80, 65, 0, 0, 0, 0.45, "Very fast, fragile"),
        new Part("Siege Treads", 130, 150, 0, 0, 0, -0.1, "Slow and solid")};
    private static final Part[] SYSTEMS = {
        armour("Booster Pack", 0, 0, "Boost recharges fast"),
        armour("Ablative Plates", 100, 0, "Take 20% less damage"),
        armour("Repair Swarm", 180, 0, "Slowly repairs parts")};
    private static final String[] PAINT_NAMES = {"Gunmetal", "Crimson", "Cobalt", "Viper", "Solar", "Violet", "Snow", "Void"};

    private static Part armour(String name, int cost, int hp, String note) {
        return new Part(name, cost, hp, 0, 0, 0, 0, note);
    }

    public static int count(int slot) {
        return slot == PAINT ? PAINT_NAMES.length : parts(slot).length;
    }

    public static Part part(int slot, int index) {
        return slot == PAINT ? armour(PAINT_NAMES[index], 0, 0, "Colour") : parts(slot)[index];
    }

    private static Part[] parts(int slot) {
        return switch (slot) {
            case HEAD -> HEADS;
            case CORE -> CORES;
            case LEFT_ARM, RIGHT_ARM -> ARMS;
            case LEGS -> LEG_SETS;
            default -> SYSTEMS;
        };
    }

    /** A bit for remembering that a part was bought. Buying an arm unlocks it for both sides. */
    public static long ownedBit(int slot, int index) {
        int group = slot == RIGHT_ARM ? LEFT_ARM : slot;
        return 1L << (group * 8 + index);
    }

    private MechParts() {}
}
