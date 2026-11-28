package io.github.itskorvael.exilebounty.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.tree.LiteralCommandNode;
import io.github.itskorvael.exilebounty.ExileBountyPlugin;
import io.github.itskorvael.exilebounty.config.Messages;
import io.github.itskorvael.exilebounty.gate.Gate;
import io.github.itskorvael.exilebounty.gate.GateBuilder;
import io.github.itskorvael.exilebounty.gate.GateJob;
import io.github.itskorvael.exilebounty.gate.GateRole;
import io.github.itskorvael.exilebounty.gate.GateType;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.Axis;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * <pre>
 *   /exilegate create   &lt;job&gt; &lt;name&gt;            build a portal in front of you
 *   /exilegate landing  &lt;name&gt;                 build the portal people ARRIVE at, where you stand
 *   /exilegate register &lt;job&gt; &lt;name&gt;            adopt the lit portal you're looking at
 *   /exilegate role     &lt;gate&gt; &lt;job&gt; [name]    give an existing portal a second job
 *   /exilegate link     &lt;a&gt; &lt;b&gt;              pair a source with a landing you already have
 *   /exilegate unlink   &lt;name&gt;
 *   /exilegate setspawn &lt;name&gt;                 move a portal's arrival point to where you stand
 *   /exilegate remove   &lt;name&gt;
 *   /exilegate list | info &lt;name&gt; | tp &lt;name&gt;
 * </pre>
 *
 * <p>A <b>job</b> is {@code entry}, {@code exit}, {@code entry-landing} or {@code exit-landing}. One portal can do two jobs
 * (the entry people step into and the landing of an exit, say); each job is its own registered gate on the same portal.
 *
 * <p>Travel is one-way. An <b>entry</b> portal (in a normal world) takes you into the
 * exile world, an <b>exit</b> portal (in the exile world) takes you out. Each is
 * paired with a <b>landing</b> portal at the other end: the portal you arrive
 * beside, which you place wherever you like and which never sends anyone anywhere.
 * Typical setup: {@code create entry Gate}, then stand in the Nether where arrivals
 * should appear and run {@code landing Gate}.
 */
public final class GateCommand {

    private static final String PERMISSION = "exilebounty.gate";
    private static final List<String> JOBS = List.of("entry", "exit", "entry-landing", "exit-landing");
    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_-]{1,32}");

    private GateCommand() {
    }

    public static LiteralCommandNode<CommandSourceStack> build(ExileBountyPlugin plugin) {
        return Commands.literal("exilegate")
                .requires(source -> source.getSender().hasPermission(PERMISSION))
                .then(Commands.literal("create")
                        .then(Commands.argument("type", StringArgumentType.word())
                                .suggests((ctx, b) -> Cmd.suggestEach(b, JOBS))
                                .then(Commands.argument("name", StringArgumentType.word())
                                        .executes(ctx -> create(ctx, plugin)))))
                .then(Commands.literal("register")
                        .then(Commands.argument("type", StringArgumentType.word())
                                .suggests((ctx, b) -> Cmd.suggestEach(b, JOBS))
                                .then(Commands.argument("name", StringArgumentType.word())
                                        .executes(ctx -> register(ctx, plugin)))))
                .then(Commands.literal("role")
                        .then(gateArg("gate", plugin)
                                .then(Commands.argument("type", StringArgumentType.word())
                                        .suggests((ctx, b) -> Cmd.suggestEach(b, JOBS))
                                        .executes(ctx -> role(ctx, plugin))
                                        .then(Commands.argument("name", StringArgumentType.word())
                                                .executes(ctx -> role(ctx, plugin))))))
                .then(Commands.literal("landing").then(gateArg("name", plugin).executes(ctx -> landing(ctx, plugin))))
                .then(Commands.literal("link")
                        .then(gateArg("a", plugin)
                                .then(gateArg("b", plugin).executes(ctx -> link(ctx, plugin)))))
                .then(Commands.literal("unlink").then(gateArg("name", plugin).executes(ctx -> unlink(ctx, plugin))))
                .then(Commands.literal("setspawn").then(gateArg("name", plugin).executes(ctx -> setSpawn(ctx, plugin))))
                .then(Commands.literal("remove").then(gateArg("name", plugin).executes(ctx -> remove(ctx, plugin))))
                .then(Commands.literal("info").then(gateArg("name", plugin).executes(ctx -> info(ctx, plugin))))
                .then(Commands.literal("tp").then(gateArg("name", plugin).executes(ctx -> teleport(ctx, plugin))))
                .then(Commands.literal("list").executes(ctx -> list(ctx, plugin)))
                .build();
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> gateArg(String argument,
                                                                              ExileBountyPlugin plugin) {
        return Commands.argument(argument, StringArgumentType.word())
                .suggests((ctx, b) -> Cmd.suggestEach(b, plugin.gates().all().stream().map(Gate::name).toList()));
    }

    // ── create / register ──────────────────────────────────────────────────

    private static int create(CommandContext<CommandSourceStack> ctx, ExileBountyPlugin plugin) {
        Player player = Cmd.player(ctx);
        if (player == null) {
            plugin.messages().send(ctx.getSource().getSender(), "generic.player-only");
            return 0;
        }
        Optional<GateJob> job = jobArg(ctx, plugin, player);
        String name = StringArgumentType.getString(ctx, "name");
        if (job.isEmpty() || !validName(name, plugin, player) || !rightWorld(plugin, player, job.get(), player.getWorld())) {
            return 0;
        }
        Gate built = GateBuilder.build(name, job.get().type(), player.getLocation(), player.getFacing());
        plugin.gates().save(built.withSpawn(arrivalSpot(player)));
        plugin.messages().send(player, job.get().role() == GateRole.SOURCE ? "gate.created" : "gate.created-landing",
                Messages.p("type", job.get().label()), Messages.p("name", name));
        return Command.SINGLE_SUCCESS;
    }

    private static int register(CommandContext<CommandSourceStack> ctx, ExileBountyPlugin plugin) {
        Player player = Cmd.player(ctx);
        if (player == null) {
            plugin.messages().send(ctx.getSource().getSender(), "generic.player-only");
            return 0;
        }
        Optional<GateJob> job = jobArg(ctx, plugin, player);
        String name = StringArgumentType.getString(ctx, "name");
        if (job.isEmpty() || !validName(name, plugin, player)) {
            return 0;
        }
        Gate detected = null;
        for (Block candidate : new Block[]{player.getTargetBlockExact(6),
                player.getLocation().getBlock(), player.getEyeLocation().getBlock()}) {
            if (candidate != null && candidate.getType() == Material.NETHER_PORTAL) {
                detected = GateBuilder.detect(name, job.get().type(), candidate);
                break;
            }
        }
        if (detected == null) {
            plugin.messages().send(player, "gate.not-portal");
            return 0;
        }
        if (!rightWorld(plugin, player, job.get(), player.getWorld()) || !jobFree(plugin, player, detected, job.get())) {
            return 0;
        }
        plugin.gates().save(detected.withSpawn(arrivalSpot(player)));
        plugin.messages().send(player, "gate.registered", Messages.p("type", job.get().label()),
                Messages.p("name", name));
        shares(plugin, player, detected);
        return Command.SINGLE_SUCCESS;
    }

    /** Where the player stands, turned to face away from the gate they were looking at. */
    private static Location arrivalSpot(Player player) {
        Location spot = player.getLocation().clone();
        spot.setYaw(spot.getYaw() + 180f);
        spot.setPitch(0f);
        return spot;
    }

    /**
     * Gives a portal that is already registered a second job on the same sheet: for example the exit landing at the gate that is
     * also an entry, or the entry landing at the gate that is also an exit. The new job is its own gate with its own partner.
     */
    private static int role(CommandContext<CommandSourceStack> ctx, ExileBountyPlugin plugin) {
        Player player = Cmd.player(ctx);
        if (player == null) {
            plugin.messages().send(ctx.getSource().getSender(), "generic.player-only");
            return 0;
        }
        String existingName = StringArgumentType.getString(ctx, "gate");
        Gate existing = plugin.gates().get(existingName).orElse(null);
        if (existing == null) {
            plugin.messages().send(player, "gate.unknown", Messages.p("name", existingName));
            return 0;
        }
        Optional<GateJob> job = jobArg(ctx, plugin, player);
        if (job.isEmpty()) {
            return 0;
        }
        String name = hasName(ctx) ? StringArgumentType.getString(ctx, "name") : existing.name() + "-" + job.get().label();
        World sheetWorld = existing.bukkitWorld();
        if (!validName(name, plugin, player) || sheetWorld == null
                || !rightWorld(plugin, player, job.get(), sheetWorld) || !jobFree(plugin, player, existing, job.get())) {
            return 0;
        }
        Gate added = new Gate(name, job.get().type(), existing.world(), existing.minX(), existing.minY(), existing.minZ(),
                existing.maxX(), existing.maxY(), existing.maxZ(), existing.axis(), null, 0, 0, 0, 0, 0, null);
        if (job.get().role() == GateRole.LANDING) {
            // People arriving here appear at this portal's front by default; setspawn moves it.
            added = added.withSpawn(frontOf(existing, sheetWorld));
        }
        plugin.gates().save(added);
        plugin.messages().send(player, "gate.role-added", Messages.p("name", existing.name()),
                Messages.p("type", job.get().label()), Messages.p("added", name));
        return Command.SINGLE_SUCCESS;
    }

    private static boolean hasName(CommandContext<CommandSourceStack> ctx) {
        try {
            StringArgumentType.getString(ctx, "name");
            return true;
        } catch (IllegalArgumentException notGiven) {
            return false;
        }
    }

    /** A spot two blocks off the portal sheet, facing it, where someone arriving there would stand. */
    private static Location frontOf(Gate gate, World world) {
        boolean alongX = gate.axis() == Axis.X;
        double x = gate.centerX() + (alongX ? 0 : 2);
        double z = gate.centerZ() + (alongX ? 2 : 0);
        float yaw = alongX ? 180f : 90f;
        return new Location(world, x, gate.minY(), z, yaw, 0f);
    }

    /** True if a portal in {@code world} can do this job: entries and exit landings are outside the exile world, the others inside. */
    private static boolean rightWorld(ExileBountyPlugin plugin, Player player, GateJob job, World world) {
        World exileWorld = plugin.exile().exileWorld();
        if (exileWorld == null) {
            plugin.messages().send(player, "exile.no-world");
            return false;
        }
        if (world.equals(exileWorld) != job.inExileWorld()) {
            plugin.messages().send(player, job.inExileWorld() ? "gate.job-wrong-world-in" : "gate.job-wrong-world-out",
                    Messages.p("job", job.label()), Messages.p("world", exileWorld.getName()));
            return false;
        }
        return true;
    }

    /** True if no gate on this portal sheet already does this job. */
    private static boolean jobFree(ExileBountyPlugin plugin, Player player, Gate sheet, GateJob job) {
        World exileWorld = plugin.exile().exileWorld();
        String exileName = exileWorld == null ? null : exileWorld.getName();
        List<Gate> onSheet = new java.util.ArrayList<>(plugin.gates().sharingSheetWith(sheet));
        plugin.gates().get(sheet.name()).ifPresent(onSheet::add); // a registered gate counts itself; a new one is not registered yet
        for (Gate other : onSheet) {
            if (other.job(exileName) == job) {
                plugin.messages().send(player, "gate.job-exists", Messages.p("job", job.label()), Messages.p("name", other.name()));
                return false;
            }
        }
        return true;
    }

    /** Tells the player which other jobs this portal sheet already does, if any. */
    private static void shares(ExileBountyPlugin plugin, CommandSender to, Gate gate) {
        var others = plugin.gates().sharingSheetWith(gate);
        if (!others.isEmpty()) {
            plugin.messages().send(to, "gate.shares", Messages.p("name", gate.name()),
                    Messages.p("others", String.join(", ", others.stream().map(Gate::name).toList())));
        }
    }

    // ── link / spawn ───────────────────────────────────────────────────────

    private static int link(CommandContext<CommandSourceStack> ctx, ExileBountyPlugin plugin) {
        CommandSender sender = ctx.getSource().getSender();
        String a = StringArgumentType.getString(ctx, "a");
        String b = StringArgumentType.getString(ctx, "b");
        for (String name : new String[]{a, b}) {
            if (!plugin.gates().exists(name)) {
                plugin.messages().send(sender, "gate.unknown", Messages.p("name", name));
                return 0;
            }
        }
        Gate first = plugin.gates().get(a).orElseThrow();
        Gate second = plugin.gates().get(b).orElseThrow();
        if (first.name().equalsIgnoreCase(second.name())) {
            plugin.messages().send(sender, "gate.link-self");
            return 0;
        }
        var exileWorld = plugin.exile().exileWorld();
        if (exileWorld == null) {
            plugin.messages().send(sender, "exile.no-world");
            return 0;
        }
        if (!Gate.canPair(first, second, exileWorld.getName())) {
            plugin.messages().send(sender, "gate.link-invalid", Messages.p("exileworld", exileWorld.getName()));
            return 0;
        }
        plugin.gates().link(a, b);
        plugin.messages().send(sender, "gate.linked", Messages.p("a", plugin.gates().get(a).orElseThrow().name()),
                Messages.p("b", plugin.gates().get(b).orElseThrow().name()));
        return Command.SINGLE_SUCCESS;
    }

    private static int unlink(CommandContext<CommandSourceStack> ctx, ExileBountyPlugin plugin) {
        CommandSender sender = ctx.getSource().getSender();
        Gate gate = find(ctx, plugin, sender);
        if (gate == null) {
            return 0;
        }
        Optional<String> partner = plugin.gates().unlink(gate.name());
        if (partner.isEmpty()) {
            plugin.messages().send(sender, "gate.not-linked", Messages.p("name", gate.name()));
            return 0;
        }
        plugin.messages().send(sender, "gate.unlinked", Messages.p("a", gate.name()), Messages.p("b", partner.get()));
        return Command.SINGLE_SUCCESS;
    }

    /**
     * Builds the landing portal for a source gate right where the player stands,
     * pairs them, and makes this spot the arrival point. A source in a normal
     * world needs its landing in the exile world; an exit's landing is outside it.
     */
    private static int landing(CommandContext<CommandSourceStack> ctx, ExileBountyPlugin plugin) {
        Player player = Cmd.player(ctx);
        if (player == null) {
            plugin.messages().send(ctx.getSource().getSender(), "generic.player-only");
            return 0;
        }
        Gate source = find(ctx, plugin, player);
        if (source == null) {
            return 0;
        }
        World exileWorld = plugin.exile().exileWorld();
        if (exileWorld == null) {
            plugin.messages().send(player, "exile.no-world");
            return 0;
        }
        if (source.role(exileWorld.getName()) != GateRole.SOURCE) {
            plugin.messages().send(player, "gate.landing-not-source", Messages.p("name", source.name()));
            return 0;
        }
        boolean needExileWorld = source.type() == GateType.ENTRY;
        if (player.getWorld().equals(exileWorld) != needExileWorld) {
            plugin.messages().send(player, needExileWorld ? "gate.landing-wrong-world-in" : "gate.landing-wrong-world-out",
                    Messages.p("world", exileWorld.getName()));
            return 0;
        }

        String name = source.name() + "-landing";
        plugin.gates().get(name).ifPresent(old -> {
            plugin.gates().remove(old.name());
            GateBuilder.dismantle(old);
        });
        Gate built = GateBuilder.build(name, source.type(), player.getLocation(), player.getFacing())
                .withSpawn(arrivalSpot(player));
        plugin.gates().save(built);
        plugin.gates().link(source.name(), name);
        plugin.messages().send(player, "gate.landing-created", Messages.p("name", source.name()),
                Messages.p("landing", name));
        return Command.SINGLE_SUCCESS;
    }

    private static int setSpawn(CommandContext<CommandSourceStack> ctx, ExileBountyPlugin plugin) {
        Player player = Cmd.player(ctx);
        if (player == null) {
            plugin.messages().send(ctx.getSource().getSender(), "generic.player-only");
            return 0;
        }
        Gate gate = find(ctx, plugin, player);
        if (gate == null) {
            return 0;
        }
        plugin.gates().save(gate.withSpawn(player.getLocation()));
        plugin.messages().send(player, "gate.spawn-set", Messages.p("name", gate.name()));
        return Command.SINGLE_SUCCESS;
    }

    // ── edit / inspect ─────────────────────────────────────────────────────

    private static int remove(CommandContext<CommandSourceStack> ctx, ExileBountyPlugin plugin) {
        CommandSender sender = ctx.getSource().getSender();
        Gate gate = find(ctx, plugin, sender);
        if (gate == null) {
            return 0;
        }
        plugin.gates().remove(gate.name());
        GateBuilder.dismantle(gate);
        plugin.messages().send(sender, "gate.removed", Messages.p("name", gate.name()));
        return Command.SINGLE_SUCCESS;
    }

    private static int info(CommandContext<CommandSourceStack> ctx, ExileBountyPlugin plugin) {
        CommandSender sender = ctx.getSource().getSender();
        Gate gate = find(ctx, plugin, sender);
        if (gate == null) {
            return 0;
        }
        String spawn = gate.hasSpawn()
                ? gate.spawnWorld() + " " + (int) gate.spawnX() + "," + (int) gate.spawnY() + "," + (int) gate.spawnZ()
                : "none";
        plugin.messages().send(sender, "gate.info", Messages.p("name", gate.name()),
                Messages.p("type", jobLabel(plugin, gate)), Messages.p("world", gate.world()),
                Messages.p("x", gate.minX()), Messages.p("y", gate.minY()), Messages.p("z", gate.minZ()),
                Messages.p("spawn", spawn), Messages.p("link", gate.link() == null ? "none" : gate.link()),
                Messages.p("role", roleLabel(plugin, gate)));
        shares(plugin, sender, gate);
        return Command.SINGLE_SUCCESS;
    }

    private static int teleport(CommandContext<CommandSourceStack> ctx, ExileBountyPlugin plugin) {
        Player player = Cmd.player(ctx);
        if (player == null) {
            plugin.messages().send(ctx.getSource().getSender(), "generic.player-only");
            return 0;
        }
        Gate gate = find(ctx, plugin, player);
        World world = gate == null ? null : gate.bukkitWorld();
        if (gate == null || world == null) {
            return 0;
        }
        // Stand two blocks off the sheet, on the side the player arrives from.
        double offsetX = gate.axis() == Axis.X ? 0 : 2;
        double offsetZ = gate.axis() == Axis.X ? 2 : 0;
        plugin.exile().teleport(player, new Location(world, gate.centerX() + offsetX, gate.minY(),
                gate.centerZ() + offsetZ, player.getLocation().getYaw(), 0));
        return Command.SINGLE_SUCCESS;
    }

    private static int list(CommandContext<CommandSourceStack> ctx, ExileBountyPlugin plugin) {
        CommandSender sender = ctx.getSource().getSender();
        var gates = plugin.gates().all();
        if (gates.isEmpty()) {
            plugin.messages().send(sender, "gate.list-none");
            return Command.SINGLE_SUCCESS;
        }
        plugin.messages().send(sender, "gate.list-header");
        for (Gate gate : gates) {
            plugin.messages().sendRaw(sender, "gate.list-line", Messages.p("name", gate.name()),
                    Messages.p("type", jobLabel(plugin, gate)), Messages.p("world", gate.world()),
                    Messages.p("x", gate.minX()), Messages.p("y", gate.minY()), Messages.p("z", gate.minZ()),
                    Messages.p("link", gate.link() == null ? "unlinked" : gate.link()),
                    Messages.p("role", roleLabel(plugin, gate)));
        }
        return Command.SINGLE_SUCCESS;
    }

    /** {@code entry}, {@code exit}, {@code entry-landing} or {@code exit-landing}: what this gate does where it stands. */
    private static String jobLabel(ExileBountyPlugin plugin, Gate gate) {
        World exileWorld = plugin.exile().exileWorld();
        return gate.job(exileWorld == null ? null : exileWorld.getName()).label();
    }

    private static String roleLabel(ExileBountyPlugin plugin, Gate gate) {
        World exileWorld = plugin.exile().exileWorld();
        GateRole role = gate.role(exileWorld == null ? null : exileWorld.getName());
        return role == GateRole.SOURCE ? "step in here" : "arrival only";
    }

    // ── helpers ────────────────────────────────────────────────────────────

    private static Gate find(CommandContext<CommandSourceStack> ctx, ExileBountyPlugin plugin, CommandSender to) {
        String name = StringArgumentType.getString(ctx, "name");
        Optional<Gate> gate = plugin.gates().get(name);
        if (gate.isEmpty()) {
            plugin.messages().send(to, "gate.unknown", Messages.p("name", name));
            return null;
        }
        return gate.get();
    }

    private static Optional<GateJob> jobArg(CommandContext<CommandSourceStack> ctx, ExileBountyPlugin plugin, Player player) {
        Optional<GateJob> job = GateJob.parse(StringArgumentType.getString(ctx, "type"));
        if (job.isEmpty()) {
            plugin.messages().send(player, "gate.bad-type");
        }
        return job;
    }

    private static boolean validName(String name, ExileBountyPlugin plugin, Player player) {
        if (!NAME.matcher(name).matches()) {
            plugin.messages().send(player, "gate.bad-name");
            return false;
        }
        if (plugin.gates().exists(name)) {
            plugin.messages().send(player, "gate.exists", Messages.p("name", name));
            return false;
        }
        return true;
    }
}
