package dev.rovia.game;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** A ball that hunts one player at a time and gets faster every time it is parried. */
final class Ricochet extends MiniGame {
    private static final int RADIUS = 20;
    private static final int SEATS = 8;
    private static final int PARRY_WINDOW = 7;
    private static final int PARRY_COOLDOWN = 14;
    private static final String[] NAMES = {"Volt", "Nim", "Sable", "Juno", "Rook", "Pix", "Ash"};

    private static final class Fighter {
        UUID player;
        Bot bot;
        String name;
        long parryUntil;
        long readyAt;
        /** How likely this computer player is to time a parry at a slow ball. */
        double skill;
        boolean alive = true;
    }

    private final List<Fighter> fighters = new ArrayList<>();
    private Entity ball;
    private Entity core;
    private Vec3 position;
    private Vec3 velocity = Vec3.ZERO;
    private Fighter target;
    private Fighter hitter;
    private double speed;
    private long nextRoundAt;
    private boolean botDecided;
    private boolean botWillParry;

    Ricochet() {
        super("ricochet", "Ricochet", new BlockPos(3400, 190, 1400));
    }

    @Override
    protected void build(ServerLevel level) {
        Builder b = new Builder(level, center);
        for (int x = -RADIUS - 3; x <= RADIUS + 3; x++) {
            for (int z = -RADIUS - 3; z <= RADIUS + 3; z++) {
                double r = Math.sqrt(x * x + z * z);
                if (r > RADIUS + 3) {
                    continue;
                }
                Block floor = r < 2 ? Blocks.SEA_LANTERN
                        : r > RADIUS - 1 && r <= RADIUS ? Blocks.MAGENTA_CONCRETE
                        : (int) r % 6 == 0 ? Blocks.CYAN_CONCRETE
                        : r > RADIUS ? Blocks.POLISHED_BLACKSTONE_BRICKS : Blocks.BLACK_CONCRETE;
                b.set(x, 0, z, floor);
                b.set(x, -1, z, Blocks.DEEPSLATE);
                if (r > RADIUS) {
                    b.set(x, 1, z, r > RADIUS + 2 ? Blocks.POLISHED_BLACKSTONE_BRICKS : Blocks.AIR);
                    for (int y = 2; y <= 12; y++) {
                        b.set(x, y, z, r > RADIUS + 2 ? Blocks.BARRIER : Blocks.AIR);
                    }
                }
            }
        }
        for (int i = 0; i < 12; i++) {
            double a = i * Math.PI / 6;
            int x = (int) Math.round(Math.cos(a) * (RADIUS + 2));
            int z = (int) Math.round(Math.sin(a) * (RADIUS + 2));
            b.fill(x, 1, z, x, 7, z, i % 2 == 0 ? Blocks.PURPLE_STAINED_GLASS : Blocks.LIGHT_BLUE_STAINED_GLASS);
            b.set(x, 8, z, Blocks.SEA_LANTERN);
        }
    }

    @Override
    protected void welcome(ServerPlayer player, ServerLevel level) {
        sendToStart(player, level);
        chat(player, "Ricochet. The ball picks a target and rushes them: right click just before it reaches you to"
                + " knock it at whoever you are looking at. It gets faster every time. Last one standing wins.");
        if (fighters.isEmpty()) {
            nextRoundAt = now + 80;
        }
    }

    @Override
    void sendToStart(ServerPlayer player, ServerLevel level) {
        double a = RANDOM.nextDouble() * Math.PI * 2;
        send(player, level, spot(Math.cos(a) * 12, 1, Math.sin(a) * 12),
                (float) Math.toDegrees(a) + 90);
    }

    @Override
    protected void reset() {
        fighters.clear();
        ball = null;
        core = null;
        target = null;
        nextRoundAt = 0;
    }

    private void start(ServerLevel level) {
        fighters.forEach(f -> {
            if (f.bot != null) {
                removeBot(f.bot);
            }
        });
        fighters.clear();
        for (ServerPlayer player : online()) {
            Fighter f = new Fighter();
            f.player = player.getUUID();
            f.name = player.getScoreboardName();
            fighters.add(f);
            GameBook.arm(player, new ItemStack(Items.NETHERITE_SWORD), "Parry Blade (right click)");
            title(player, "§dRICOCHET", "Right click to parry");
        }
        for (int i = 0; fighters.size() < SEATS; i++) {
            Fighter f = new Fighter();
            f.name = NAMES[i % NAMES.length];
            f.skill = 0.75 + RANDOM.nextDouble() * 0.2;
            fighters.add(f);
        }
        for (int i = 0; i < fighters.size(); i++) {
            double a = i * Math.PI * 2 / fighters.size();
            Vec3 at = spot(Math.cos(a) * 14, 1, Math.sin(a) * 14);
            Fighter f = fighters.get(i);
            if (f.player == null) {
                f.bot = spawnBot(level, f.name, at);
                face(f.bot, spot(0, 1, 0));
            } else {
                ServerPlayer player = server.getPlayerList().getPlayer(f.player);
                send(player, level, at, (float) Math.toDegrees(a) + 90);
            }
        }
        position = spot(0, 5, 0);
        ball = block(level, position, Blocks.CRYING_OBSIDIAN, -0.4f, 0.8f, 0.8f, 0.8f);
        core = block(level, position, Blocks.MAGENTA_STAINED_GLASS, -0.55f, 1.1f, 1.1f, 1.1f);
        core.setGlowingTag(true);
        speed = 0.45;
        hitter = null;
        aim(fighters.get(RANDOM.nextInt(fighters.size())));
        // A moment to get ready before it moves.
        velocity = Vec3.ZERO;
    }

    private LivingEntity body(Fighter f) {
        return f.bot != null ? f.bot.body : server.getPlayerList().getPlayer(f.player);
    }

    private void aim(Fighter next) {
        target = next;
        botDecided = false;
        if (next.player != null) {
            ServerPlayer player = server.getPlayerList().getPlayer(next.player);
            if (player != null) {
                title(player, "", "§cThe ball is after you!");
                player.playSound(SoundEvents.NOTE_BLOCK_PLING.value(), 1f, 1.6f);
            }
        }
    }

    @Override
    protected void used(ServerPlayer player) {
        for (Fighter f : fighters) {
            if (player.getUUID().equals(f.player) && f.alive && now >= f.readyAt) {
                f.readyAt = now + PARRY_COOLDOWN;
                f.parryUntil = now + PARRY_WINDOW;
                player.swing(InteractionHand.MAIN_HAND, true);
                sound((ServerLevel) player.level(), player.position(), SoundEvents.PLAYER_ATTACK_SWEEP, 1.3f);
            }
        }
    }

    @Override
    protected boolean clicked(ServerPlayer player, Entity entity, boolean attack) {
        used(player);
        return true;
    }

    @Override
    protected void left(ServerPlayer player) {
        for (Fighter f : fighters) {
            if (player.getUUID().equals(f.player)) {
                f.alive = false;
            }
        }
    }

    private List<Fighter> alive() {
        return fighters.stream().filter(f -> f.alive && body(f) != null).toList();
    }

    @Override
    protected void update(ServerLevel level) {
        if (ball == null) {
            if (now >= nextRoundAt) {
                start(level);
                nextRoundAt = now + 30;
            }
            return;
        }
        List<Fighter> left = alive();
        if (left.size() <= 1) {
            finish(level, left.isEmpty() ? null : left.get(0));
            return;
        }
        if (!target.alive || body(target) == null) {
            aim(left.get(RANDOM.nextInt(left.size())));
        }
        // Computer players circle slowly and stay away from each other.
        for (Fighter f : left) {
            if (f.bot != null) {
                double a = Math.atan2(f.bot.pos().z - center.getZ(), f.bot.pos().x - center.getX()) + 0.15;
                walk(level, f.bot, f == target ? null : spot(Math.cos(a) * 13, 1, Math.sin(a) * 13), 0.07);
                if (f == target) {
                    face(f.bot, position);
                }
            }
        }
        for (ServerPlayer player : online()) {
            if (now % 10 == 0) {
                say(player, "Left: " + left.size() + "   Ball speed " + Math.round(speed * 20)
                        + (player.getUUID().equals(target.player) ? "   §cIT'S COMING FOR YOU" : "   Target: "
                        + target.name));
            }
        }
        if (now < nextRoundAt) {
            return;
        }
        Vec3 aimAt = body(target).position().add(0, 1.1, 0);
        Vec3 want = aimAt.subtract(position).normalize().scale(speed);
        // It curves in, faster balls turning harder.
        velocity = velocity.scale(0.72).add(want.scale(0.28));
        if (velocity.length() > 0.01) {
            velocity = velocity.normalize().scale(speed);
        }
        if (position.distanceTo(aimAt) < speed * 2.5) {
            velocity = want;
        }
        position = position.add(velocity);
        position = new Vec3(position.x, Math.max(center.getY() + 1.5, position.y), position.z);
        ball.setPos(position);
        core.setPos(position);
        level.sendParticles(ParticleTypes.WITCH, position.x, position.y, position.z, 3, 0.1, 0.1, 0.1, 0);
        double distance = position.distanceTo(aimAt);
        if (target.bot != null && !botDecided && distance < speed * 4 + 1) {
            botDecided = true;
            // The faster it is, the likelier they are to fumble.
            botWillParry = RANDOM.nextDouble() < target.skill - (speed - 0.45) * 0.28;
        }
        if (distance < Math.max(1.4, speed * 1.2)) {
            boolean parried = target.bot != null ? botWillParry
                    : SaveData.boosted(target.player) || now <= target.parryUntil;
            if (parried) {
                parry(level, left);
            } else {
                strike(level, target);
            }
        }
    }

    private void parry(ServerLevel level, List<Fighter> left) {
        Fighter from = target;
        Fighter next = null;
        LivingEntity body = body(from);
        if (from.player != null) {
            Vec3 look = body.getLookAngle();
            double best = -2;
            for (Fighter f : left) {
                if (f != from) {
                    double dot = body(f).position().add(0, 1, 0).subtract(body.getEyePosition()).normalize().dot(look);
                    if (dot > best) {
                        best = dot;
                        next = f;
                    }
                }
            }
        } else {
            List<Fighter> others = left.stream().filter(f -> f != from).toList();
            next = others.get(RANDOM.nextInt(others.size()));
            from.bot.body.swing(InteractionHand.MAIN_HAND, true);
        }
        hitter = from;
        from.readyAt = now + 2;
        from.parryUntil = 0;
        speed = Math.min(2.2, speed + 0.09);
        velocity = body(next).position().add(0, 1.1, 0).subtract(position).normalize().scale(speed).add(0, 0.25, 0);
        level.sendParticles(ParticleTypes.SWEEP_ATTACK, position.x, position.y, position.z, 3, 0.3, 0.3, 0.3, 0);
        sound(level, position, SoundEvents.ANVIL_PLACE, (float) Math.min(2, 0.8 + speed));
        aim(next);
    }

    private void strike(ServerLevel level, Fighter victim) {
        victim.alive = false;
        level.sendParticles(ParticleTypes.EXPLOSION, position.x, position.y, position.z, 4, 0.4, 0.4, 0.4, 0);
        sound(level, position, SoundEvents.GENERIC_EXPLODE.value(), 1.4f);
        tell(victim.name + " is out" + (hitter != null && hitter != victim ? " (sent by " + hitter.name + ")" : "") + ".");
        if (hitter != null && hitter.player != null) {
            SaveData.of(hitter.player).ricochetKills++;
        }
        if (victim.bot != null) {
            removeBot(victim.bot);
            victim.bot = null;
            victim.player = null;
        } else {
            ServerPlayer player = server.getPlayerList().getPlayer(victim.player);
            if (player != null) {
                GameBook.disarm(player);
                send(player, level, spot(0, 9, RADIUS + 1), 180);
            }
        }
        // A fresh, slower serve.
        speed = 0.45;
        hitter = null;
        position = spot(0, 5, 0);
        velocity = Vec3.ZERO;
        nextRoundAt = now + 30;
        List<Fighter> left = alive();
        if (!left.isEmpty()) {
            aim(left.get(RANDOM.nextInt(left.size())));
        }
    }

    private void finish(ServerLevel level, Fighter winner) {
        for (ServerPlayer player : online()) {
            title(player, winner == null ? "§7No winner" : "§e" + winner.name + " wins!", "Next round soon");
            GameBook.disarm(player);
        }
        if (winner != null && winner.player != null) {
            SaveData.of(winner.player).ricochetWins++;
            SaveData.save();
        }
        remove(ball);
        remove(core);
        ball = null;
        nextRoundAt = now + 140;
    }
}
