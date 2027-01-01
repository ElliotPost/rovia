package dev.rovia.game;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Interaction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** One Warden hunts; everyone else hacks terminals to open the way out. */
final class BlackoutLab extends MiniGame {
    private static final int HALF = 22;
    private static final int SEATS = 5;
    private static final int NEEDED = 4;
    private static final int HACK_TICKS = 220;
    private static final int FROZEN_TICKS = 900;
    private static final String[] NAMES = {"Mika", "Tobin", "Wren", "Cass", "Olu"};
    private static final int[][] TERMINALS = {{-18, -18}, {18, -18}, {-18, 18}, {18, 18}, {0, -18}, {0, 18}};
    private static final int[][] PODS = {{-18, 0}, {18, 0}, {-6, 6}, {6, -6}};
    private static final int[] EXITS = {-HALF, HALF};

    private enum State { FREE, DOWN, CARRIED, FROZEN, OUT, ESCAPED }

    private static final class Person {
        UUID player;
        Bot bot;
        String name;
        State state = State.FREE;
        int frost;
        Pod pod;
        Terminal hacking;
    }

    private static final class Terminal {
        Interaction box;
        Vec3 at;
        int progress;
        BlockPos screen;
    }

    private static final class Pod {
        Interaction box;
        Vec3 at;
        Person held;
    }

    private static final class Exit {
        Interaction box;
        int z;
        int progress;
        boolean open;
    }

    private final List<Person> people = new ArrayList<>();
    private final List<Terminal> terminals = new ArrayList<>();
    private final List<Pod> pods = new ArrayList<>();
    private final List<Exit> exits = new ArrayList<>();
    private Person warden;
    private Person carried;
    private boolean running;
    private long startAt;
    private long wardenFrom;
    private long readyAt;

    BlackoutLab() {
        super("blackout", "Blackout Lab", new BlockPos(3800, 160, 1400));
    }

    @Override
    protected void build(ServerLevel level) {
        Builder b = new Builder(level, center);
        for (int x = -HALF - 5; x <= HALF + 5; x++) {
            for (int z = -HALF - 5; z <= HALF + 5; z++) {
                boolean inside = Math.abs(x) <= HALF && Math.abs(z) <= HALF;
                b.set(x, 0, z, !inside ? Blocks.SMOOTH_STONE
                        : (x / 2 + z / 2 & 1) == 0 ? Blocks.LIGHT_GRAY_CONCRETE : Blocks.GRAY_CONCRETE);
                boolean outer = Math.abs(x) == HALF && Math.abs(z) <= HALF || Math.abs(z) == HALF && Math.abs(x) <= HALF;
                boolean inner = inside && (Math.abs(x) == 9 || Math.abs(z) == 9);
                // Two ways through every stretch of inner wall, so nobody is ever cornered.
                boolean door = Math.abs(x) == 9 && (Math.abs(Math.abs(z) - 15) <= 1 || Math.abs(z) <= 1
                        || Math.abs(Math.abs(z) - 5) <= 0)
                        || Math.abs(z) == 9 && (Math.abs(Math.abs(x) - 15) <= 1 || Math.abs(x) <= 1);
                for (int y = 1; y <= 5; y++) {
                    Block block = outer ? (y == 3 ? Blocks.IRON_BLOCK : Blocks.POLISHED_DEEPSLATE)
                            : inner && !(door && y <= 3) ? (y == 1 ? Blocks.POLISHED_DEEPSLATE
                                    : y == 3 && (x + z) % 5 == 0 ? Blocks.GLASS : Blocks.WHITE_CONCRETE)
                            : Blocks.AIR;
                    b.set(x, y, z, block);
                }
                b.set(x, 6, z, !inside || x % 6 == 0 && z % 6 == 0 ? Blocks.SEA_LANTERN : Blocks.BARRIER);
                if (!inside && (Math.abs(x) == HALF + 5 || Math.abs(z) == HALF + 5)) {
                    b.fill(x, 1, z, x, 4, z, Blocks.BARRIER);
                }
            }
        }
        // Crates and benches to break the line of sight.
        for (int[] c : new int[][] {{-15, -5}, {15, 5}, {-4, -15}, {4, 15}, {-14, 13}, {14, -13}, {3, 3}, {-3, -3}}) {
            b.fill(c[0], 1, c[1], c[0] + 1, 2, c[1], Blocks.BARREL);
            b.set(c[0], 1, c[1] + 1, Blocks.SMOOTH_STONE_SLAB);
        }
    }

    @Override
    protected void welcome(ServerPlayer player, ServerLevel level) {
        sendToStart(player, level);
        chat(player, "Blackout Lab. Survivors: click a terminal and stay by it to hack it. Hack " + NEEDED
                + ", open an exit and get out. Click a teammate's freeze pod to free them. Warden: hit a survivor to"
                + " knock them down, click them to pick them up, then click a pod.");
        if (!running) {
            startAt = now + 100;
        }
    }

    @Override
    void sendToStart(ServerPlayer player, ServerLevel level) {
        send(player, level, spot(RANDOM.nextInt(5) - 2, 1, 0), 180);
    }

    @Override
    protected void reset() {
        people.clear();
        terminals.clear();
        pods.clear();
        exits.clear();
        warden = null;
        carried = null;
        running = false;
        startAt = 0;
    }

    private void start(ServerLevel level) {
        List<Bot> old = List.copyOf(bots);
        old.forEach(this::removeBot);
        terminals.forEach(t -> remove(t.box));
        pods.forEach(p -> remove(p.box));
        exits.forEach(e -> remove(e.box));
        reset();
        build(level);
        for (int[] t : TERMINALS) {
            Terminal terminal = new Terminal();
            terminal.at = spot(t[0], 1, t[1]);
            terminal.screen = BlockPos.containing(terminal.at);
            level.setBlock(terminal.screen, Blocks.REDSTONE_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
            terminal.box = button(level, terminal.at, 1.15f, 1.15f, "Terminal 0%");
            terminals.add(terminal);
        }
        for (int[] p : PODS) {
            Pod pod = new Pod();
            pod.at = spot(p[0], 1, p[1]);
            block(level, pod.at, Blocks.LIGHT_BLUE_STAINED_GLASS, 0f, 1.3f, 2.4f, 1.3f);
            block(level, pod.at, Blocks.PACKED_ICE, 0f, 1.5f, 0.2f, 1.5f);
            pod.box = button(level, pod.at, 1.5f, 2.4f, "Freeze pod");
            pods.add(pod);
        }
        for (int z : EXITS) {
            Exit exit = new Exit();
            exit.z = z;
            for (int x = -2; x <= 2; x++) {
                for (int y = 1; y <= 3; y++) {
                    level.setBlock(center.offset(x, y, z), Blocks.IRON_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
            }
            exit.box = button(level, spot(3, 1.5, z - Integer.signum(z)), 0.8f, 0.9f, "Exit (needs power)");
            exits.add(exit);
        }
        for (ServerPlayer player : online()) {
            Person person = new Person();
            person.player = player.getUUID();
            person.name = player.getScoreboardName();
            people.add(person);
        }
        for (int i = 0; people.size() < SEATS; i++) {
            Person person = new Person();
            person.name = NAMES[i % NAMES.length];
            people.add(person);
        }
        warden = people.get(RANDOM.nextInt(people.size()));
        for (int i = 0; i < people.size(); i++) {
            Person person = people.get(i);
            Vec3 at = person == warden ? spot(0, 1, 0) : spot((i % 2 == 0 ? -1 : 1) * (13 + i), 1, i < 3 ? -13 : 13);
            if (person.player == null) {
                person.bot = spawnBot(level, person == warden ? "§cTHE WARDEN" : person.name, at);
            } else {
                ServerPlayer player = server.getPlayerList().getPlayer(person.player);
                GameBook.disarm(player);
                player.removeAllEffects();
                send(player, level, at, 0);
                title(player, person == warden ? "§cYou are the WARDEN" : "§aSURVIVE",
                        person == warden ? "Freeze them all" : "Hack " + NEEDED + " terminals and escape");
            }
        }
        running = true;
        // The survivors get a head start.
        // An eternal Warden needs no head start.
        wardenFrom = untouchable(warden) ? now : now + 120;
    }

    private Vec3 where(Person person) {
        LivingEntity body = body(person);
        return body == null ? spot(0, 1, 0) : body.position();
    }

    private LivingEntity body(Person person) {
        return person.bot != null ? person.bot.body : person.player == null ? null
                : server.getPlayerList().getPlayer(person.player);
    }

    private Person personOf(Entity entity) {
        return people.stream().filter(p -> body(p) == entity).findFirst().orElse(null);
    }

    private long hacked() {
        return terminals.stream().filter(t -> t.progress >= HACK_TICKS).count();
    }

    private void move(ServerLevel level, Person person, Vec3 to) {
        if (person.bot != null) {
            person.bot.body.setDeltaMovement(Vec3.ZERO);
            person.bot.body.teleportTo(to.x, to.y, to.z);
        } else if (body(person) instanceof ServerPlayer player) {
            player.teleportTo(level, to.x, to.y, to.z, java.util.Set.of(), player.getYRot(), player.getXRot(), false);
        }
    }

    @Override
    protected boolean clicked(ServerPlayer player, Entity entity, boolean attack) {
        Person me = personOf(player);
        if (!running || me == null || me.state != State.FREE) {
            return true;
        }
        ServerLevel level = (ServerLevel) player.level();
        if (me == warden) {
            if (now < wardenFrom) {
                return true;
            }
            Person other = personOf(entity);
            if (other != null) {
                if (other.state == State.FREE) {
                    knockDown(level, other);
                } else if (other.state == State.DOWN) {
                    pickUp(other);
                }
            }
            for (Pod pod : pods) {
                if (entity == pod.box && carried != null && pod.held == null) {
                    freeze(level, pod, carried);
                }
            }
            return true;
        }
        for (Terminal terminal : terminals) {
            if (entity == terminal.box && terminal.progress < HACK_TICKS) {
                me.hacking = terminal;
                say(player, "Hacking... stay close");
            }
        }
        for (Pod pod : pods) {
            if (entity == pod.box && pod.held != null) {
                thaw(level, pod);
            }
        }
        for (Exit exit : exits) {
            if (entity == exit.box) {
                if (hacked() < NEEDED) {
                    say(player, "No power yet. Hack " + (NEEDED - hacked()) + " more.");
                } else {
                    openingExit(level, exit, Eternal.in(player) ? 100 : 25);
                }
            }
        }
        return true;
    }

    private void openingExit(ServerLevel level, Exit exit, int amount) {
        if (exit.open) {
            return;
        }
        exit.progress += amount;
        sound(level, exit.box.position(), SoundEvents.LEVER_CLICK, 0.8f + exit.progress / 100f);
        if (exit.progress >= 100) {
            exit.open = true;
            for (int x = -2; x <= 2; x++) {
                for (int y = 1; y <= 3; y++) {
                    level.setBlock(center.offset(x, y, exit.z), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
            }
            sound(level, exit.box.position(), SoundEvents.IRON_DOOR_OPEN, 0.5f);
            tell("An exit is open!");
        }
    }

    private void knockDown(ServerLevel level, Person person) {
        if (untouchable(person)) {
            return;
        }
        person.state = State.DOWN;
        person.hacking = null;
        person.frost = 240;
        if (body(person) instanceof ServerPlayer player) {
            player.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 240, 9, false, false, false));
            title(player, "§cDOWN", "");
        } else {
            person.bot.body.setShiftKeyDown(true);
        }
        sound(level, where(person), SoundEvents.PLAYER_HURT, 0.6f);
        tell(person.name + " is down!");
    }

    private static boolean untouchable(Person person) {
        return person.player != null && SaveData.boosted(person.player);
    }

    private void pickUp(Person person) {
        if (carried == null) {
            carried = person;
            person.state = State.CARRIED;
        }
    }

    private void freeze(ServerLevel level, Pod pod, Person person) {
        carried = null;
        pod.held = person;
        person.pod = pod;
        person.state = State.FROZEN;
        person.frost = FROZEN_TICKS;
        move(level, person, pod.at.add(0, 0.2, 0));
        sound(level, pod.at, SoundEvents.GLASS_PLACE, 0.5f);
        tell(person.name + " has been frozen! Free them before they're gone.");
    }

    private void thaw(ServerLevel level, Pod pod) {
        Person person = pod.held;
        pod.held = null;
        person.pod = null;
        pod.box.setCustomName(net.minecraft.network.chat.Component.literal("Freeze pod"));
        stand(person);
        move(level, person, pod.at.add(1.5, 0, 0));
        sound(level, pod.at, SoundEvents.GLASS_BREAK, 1f);
        tell(person.name + " was freed!");
    }

    private void stand(Person person) {
        person.state = State.FREE;
        if (body(person) instanceof ServerPlayer player) {
            player.removeAllEffects();
        } else {
            person.bot.body.setShiftKeyDown(false);
        }
    }

    private void lose(ServerLevel level, Person person, State state) {
        person.state = state;
        person.hacking = null;
        if (person.bot != null) {
            removeBot(person.bot);
            person.bot = null;
            person.player = null;
        } else if (body(person) instanceof ServerPlayer player) {
            player.removeAllEffects();
            send(player, level, spot(0, 7.2, 0), player.getYRot());
        }
    }

    @Override
    protected void left(ServerPlayer player) {
        people.stream().filter(p -> player.getUUID().equals(p.player)).forEach(p -> {
            if (carried == p) {
                carried = null;
            }
            if (p.pod != null) {
                p.pod.held = null;
            }
            p.state = State.OUT;
            p.player = null;
            if (p == warden && running) {
                finish(true, "The Warden left.");
            }
        });
    }

    @Override
    protected void update(ServerLevel level) {
        if (!running) {
            if (startAt > 0 && now >= startAt) {
                startAt = 0;
                start(level);
            }
            return;
        }
        for (Person person : people) {
            if (person == warden || person.state == State.OUT || person.state == State.ESCAPED) {
                continue;
            }
            switch (person.state) {
                case DOWN -> {
                    if (--person.frost <= 0) {
                        stand(person);
                    } else if (person.bot != null) {
                        walk(level, person.bot, null, 0);
                    }
                }
                case CARRIED -> move(level, person, where(warden).add(0, 1.4, 0));
                case FROZEN -> {
                    move(level, person, person.pod.at.add(0, 0.2, 0));
                    person.frost--;
                    if (person.frost % 20 == 0) {
                        person.pod.box.setCustomName(net.minecraft.network.chat.Component.literal(
                                person.name + " " + person.frost / 20 + "s"));
                    }
                    if (person.frost <= 0) {
                        Pod pod = person.pod;
                        pod.held = null;
                        pod.box.setCustomName(net.minecraft.network.chat.Component.literal("Freeze pod"));
                        tell(person.name + " was frozen solid.");
                        lose(level, person, State.OUT);
                    }
                }
                default -> free(level, person);
            }
            for (Exit exit : exits) {
                if (exit.open && person.state == State.FREE && (where(person).z - center.getZ()) * Integer.signum(exit.z)
                        > HALF + 1) {
                    tell(person.name + " escaped!");
                    if (person.player != null) {
                        SaveData.of(person.player).labEscapes++;
                    }
                    lose(level, person, State.ESCAPED);
                }
            }
        }
        if (!running) {
            return;
        }
        if (warden.bot != null) {
            hunt(level);
        }
        boolean any = people.stream().anyMatch(p -> p != warden && (p.state == State.FREE || p.state == State.DOWN));
        boolean held = people.stream().anyMatch(p -> p != warden && (p.state == State.CARRIED
                || p.state == State.FROZEN));
        // With nobody left on their feet there is no one to free the frozen.
        if (!any && !(held && carried != null && people.stream().anyMatch(p -> p.state == State.DOWN))) {
            long escaped = people.stream().filter(p -> p.state == State.ESCAPED).count();
            finish(escaped == 0, escaped + " escaped.");
            return;
        }
        if (now % 10 == 0) {
            for (ServerPlayer player : online()) {
                Person me = personOf(player);
                say(player, "Terminals " + hacked() + "/" + NEEDED
                        + (me != null && me.hacking != null ? "   Hacking " + me.hacking.progress * 100 / HACK_TICKS + "%"
                        : "") + (me == warden && carried != null ? "   Carrying " + carried.name : "")
                        + (me == warden && now < wardenFrom ? "   Wait " + (wardenFrom - now) / 20 : ""));
            }
        }
    }

    /** A survivor on their feet: hacking, and for the computer, deciding where to be. */
    private void free(ServerLevel level, Person person) {
        if (person.hacking != null) {
            Terminal t = person.hacking;
            if (where(person).distanceTo(t.at) > 2.8 || t.progress >= HACK_TICKS) {
                person.hacking = null;
            } else {
                t.progress = untouchable(person) ? HACK_TICKS : t.progress + 1;
                if (t.progress % 22 == 0) {
                    t.box.setCustomName(net.minecraft.network.chat.Component.literal(
                            "Terminal " + t.progress * 100 / HACK_TICKS + "%"));
                    sound(level, t.at, SoundEvents.NOTE_BLOCK_BIT.value(), 0.8f + RANDOM.nextFloat());
                }
                if (t.progress >= HACK_TICKS) {
                    level.setBlock(t.screen, Blocks.EMERALD_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
                    t.box.setCustomName(net.minecraft.network.chat.Component.literal("Hacked"));
                    tell("Terminal hacked (" + hacked() + "/" + NEEDED + ")");
                }
            }
        }
        if (person.bot == null) {
            return;
        }
        Vec3 me = person.bot.pos();
        Vec3 danger = where(warden);
        Vec3 goal = null;
        if (now >= wardenFrom - 60 && me.distanceTo(danger) < 9) {
            // Run for whichever corner is furthest from the Warden.
            person.hacking = null;
            double best = -1;
            for (int[] t : TERMINALS) {
                Vec3 at = spot(t[0], 1, t[1]);
                double score = at.distanceTo(danger) - at.distanceTo(me) * 0.6;
                if (score > best) {
                    best = score;
                    goal = at;
                }
            }
        } else if (person.hacking == null) {
            Pod frozen = pods.stream().filter(p -> p.held != null && p.at.distanceTo(danger) > 10).findFirst()
                    .orElse(null);
            if (frozen != null) {
                goal = frozen.at.add(1.3, 0, 0);
                if (me.distanceTo(frozen.at) < 2.5) {
                    thaw(level, frozen);
                }
            } else if (hacked() < NEEDED) {
                Terminal t = terminals.stream().filter(x -> x.progress < HACK_TICKS)
                        .min(Comparator.comparingDouble(x -> x.at.distanceTo(me))).orElse(null);
                if (t != null) {
                    goal = t.at.add(t.at.x > center.getX() ? -1.3 : 1.3, 0, 0);
                    if (me.distanceTo(t.at) < 2.2) {
                        person.hacking = t;
                    }
                }
            } else {
                Exit exit = exits.stream().min(Comparator.comparingDouble(x -> x.box.position().distanceTo(me)))
                        .orElseThrow();
                if (exit.open) {
                    goal = spot(0, 1, exit.z + 3 * Integer.signum(exit.z));
                } else {
                    goal = exit.box.position().add(0, -0.5, 0);
                    if (me.distanceTo(goal) < 2 && now % 20 == 0) {
                        openingExit(level, exit, 20);
                    }
                }
            }
        }
        walk(level, person.bot, person.hacking != null ? null : goal, 0.19);
    }

    private void hunt(ServerLevel level) {
        if (now < wardenFrom) {
            walk(level, warden.bot, null, 0);
            return;
        }
        Vec3 me = warden.bot.pos();
        Vec3 goal = null;
        if (carried != null) {
            Pod pod = pods.stream().filter(p -> p.held == null)
                    .min(Comparator.comparingDouble(p -> p.at.distanceTo(me))).orElse(null);
            if (pod != null) {
                goal = pod.at.add(1.2, 0, 0);
                if (me.distanceTo(pod.at) < 2.5) {
                    freeze(level, pod, carried);
                }
            }
        } else {
            Person prey = people.stream().filter(p -> p != warden && (p.state == State.FREE || p.state == State.DOWN)
                    && !untouchable(p)).min(Comparator.comparingDouble(p -> where(p).distanceTo(me))).orElse(null);
            if (prey != null) {
                goal = where(prey);
                if (me.distanceTo(goal) < 2.2 && now >= readyAt) {
                    readyAt = now + 30;
                    warden.bot.body.swing(InteractionHand.MAIN_HAND, true);
                    if (prey.state == State.FREE) {
                        knockDown(level, prey);
                    } else {
                        pickUp(prey);
                    }
                }
            }
        }
        // Slower than a sprinting player, and it pauses after each blow.
        walk(level, warden.bot, now < readyAt - 12 ? null : goal, 0.205);
        if (now % 16 == 0) {
            sound(level, me, SoundEvents.WARDEN_HEARTBEAT, 1f);
            level.sendParticles(ParticleTypes.SMOKE, me.x, me.y + 1, me.z, 10, 0.3, 0.5, 0.3, 0);
        }
    }

    private void finish(boolean wardenWins, String how) {
        running = false;
        carried = null;
        for (ServerPlayer player : online()) {
            title(player, wardenWins ? "§cTHE WARDEN WINS" : "§aSURVIVORS ESCAPE", how + " Next round soon.");
            player.removeAllEffects();
        }
        SaveData.save();
        startAt = now + 200;
    }
}
