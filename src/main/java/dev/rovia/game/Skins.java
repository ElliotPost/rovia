package dev.rovia.game;

import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import dev.rovia.mixin.MannequinInvoker;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.item.component.ResolvableProfile;

/** Dresses computer characters in the mod's own skins (see tools/make_skins.py). */
final class Skins {
    private static final String[] HUSKS = {"husk0", "husk1", "husk2"};

    /** Picks the skin from the character's name; colour codes and "Lost" don't count. */
    static void wear(Mannequin body, String name) {
        String key = name.replaceAll("§.", "").replace("Lost ", "").toLowerCase(java.util.Locale.ROOT)
                .replace(' ', '_');
        if (key.equals("husk")) {
            key = HUSKS[Math.floorMod(body.getUUID().hashCode(), HUSKS.length)];
        }
        JsonObject profile = new JsonObject();
        profile.addProperty("texture", "rovia:entity/skin/" + key);
        profile.addProperty("model", "wide");
        ResolvableProfile.CODEC.parse(JsonOps.INSTANCE, profile).result()
                .ifPresent(((MannequinInvoker) body)::rovia$setProfile);
    }

    private Skins() {}
}
