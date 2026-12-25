package dev.toka.protect.command;

import dev.toka.protect.log.TimeSpan;
import cn.nukkit.Player;
import cn.nukkit.command.Command;
import cn.nukkit.command.CommandSender;
import cn.nukkit.command.data.CommandEnum;
import cn.nukkit.command.data.CommandParamType;
import cn.nukkit.command.data.CommandParameter;
import dev.toka.protect.Feature;
import dev.toka.protect.Main;
import dev.toka.protect.flag.*;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.CompletableFuture;

/** /protect: look at the rules here, and for administrators change them layer by layer. */
public final class ProtectCommand extends Command {
    private static final String[] VALUES = {"allow", "deny", "inherit"};
    public static final String CLAIM_FLY = "tokaland.fly.claim";
    /** Basics first; the topics for administrators follow, one page group each. */
    public static final List<HelpPages.Section> SECTIONS = List.of(
            new HelpPages.Section("read", null, List.of("flags", "info", "menu", "fly", "outline")),
            new HelpPages.Section("flags", "tokaprotect.admin", List.of("status", "show", "set", "layers", "enforce", "reset", "reload", "permissions")),
            new HelpPages.Section("log", "tokaprotect.admin", List.of("log", "logCheck", "logPlayer", "logCommands", "logStats")),
            new HelpPages.Section("rollback", "tokaprotect.admin", List.of("rollback", "rollbackConfirm")),
            new HelpPages.Section("isolate", "tokaprotect.admin", List.of("isolate", "isolateNote")),
            new HelpPages.Section("inventory", "tokaprotect.admin", List.of("inv", "invNote")));
    private final Main plugin;
    private final HelpPages help;

    public ProtectCommand(Main plugin) {
        super("protect", "全服保護", "/protect help");
        setAliases(new String[]{"ptc"});
        this.plugin = plugin;
        help = new HelpPages("protect", SECTIONS, plugin::text, (sender, permission) -> plugin.isAdmin(sender));
        setPermission("tokaprotect.use;tokaprotect.admin;tokaprotect.outline");
        refreshNames();
    }

    private static CommandParameter word(String id, boolean optional, String enumName, String... values) {
        return CommandParameter.newEnum(id, optional, new CommandEnum(enumName, values));
    }

    /** Builds the Tab overloads again; the worlds offered are the ones loaded now. */
    public void refreshNames() {
        // the client refuses a list with a capital letter in it (and crashes), so worlds are offered in lower case; the lookup ignores case
        String[] worlds = plugin.getServer().getLevels().values().stream().map(l -> l.getFolderName().toLowerCase(java.util.Locale.ROOT)).distinct().sorted().toArray(String[]::new);
        CommandParameter world = worlds.length == 0 ? CommandParameter.newType("target", CommandParamType.STRING) : word("target", false, "TokaProtectWorld", worlds);
        // Built aside and swapped in whole: the network thread encodes the command list at any moment, and a half-built map would leave enum references dangling.
        var rebuiltParams = new java.util.HashMap<String, cn.nukkit.command.data.CommandParameter[]>();
        rebuiltParams.put("read", new CommandParameter[]{word("action", false, "TokaProtectRead", "flags", "info", "status", "admin", "reload")});
        rebuiltParams.put("menuWorld", new CommandParameter[]{word("action", false, "TokaProtectMenu", "admin"), word("layer", false, "TokaProtectLayerWorld", "world"), world});
        rebuiltParams.put("menuRegion", new CommandParameter[]{word("action", false, "TokaProtectMenu", "admin"), word("layer", false, "TokaProtectLayerRegion", "region"),
                CommandParameter.newType("target", CommandParamType.STRING)});
        rebuiltParams.put("fly", new CommandParameter[]{word("action", false, "TokaProtectFly", "fly"), word("value", true, "TokaProtectFlyValue", "on", "off")});
        rebuiltParams.put("outline", new CommandParameter[]{word("action", false, "TokaProtectOutline", "outline"), word("value", true, "TokaProtectFlyValue", "on", "off")});
        rebuiltParams.put("help", new CommandParameter[]{word("action", false, "TokaProtectHelp", "help"), CommandParameter.newType("page", true, CommandParamType.INT)});
        rebuiltParams.put("logHere", new CommandParameter[]{word("action", false, "TokaProtectLog", "log"), word("what", false, "TokaProtectLogHere", "here"),
                CommandParameter.newType("radius", true, CommandParamType.INT), CommandParameter.newType("time", true, CommandParamType.STRING), CommandParameter.newType("page", true, CommandParamType.INT)});
        rebuiltParams.put("logOther", new CommandParameter[]{word("action", false, "TokaProtectLog", "log"), word("what", false, "TokaProtectLogOther", "check", "stats")});
        rebuiltParams.put("logPlayer", new CommandParameter[]{word("action", false, "TokaProtectLog", "log"), word("what", false, "TokaProtectLogPlayer", "player"),
                CommandParameter.newType("name", CommandParamType.STRING), CommandParameter.newType("time", true, CommandParamType.STRING), CommandParameter.newType("page", true, CommandParamType.INT)});
        rebuiltParams.put("logCommands", new CommandParameter[]{word("action", false, "TokaProtectLog", "log"), word("what", false, "TokaProtectLogCommands", "commands"),
                CommandParameter.newType("name", true, CommandParamType.STRING), CommandParameter.newType("time", true, CommandParamType.STRING), CommandParameter.newType("page", true, CommandParamType.INT)});
        rebuiltParams.put("rollbackHere", new CommandParameter[]{word("action", false, "TokaProtectRollback", "rollback"), word("what", false, "TokaProtectRollbackHere", "here"),
                CommandParameter.newType("radius", true, CommandParamType.INT), CommandParameter.newType("time", true, CommandParamType.STRING)});
        rebuiltParams.put("rollbackPlayer", new CommandParameter[]{word("action", false, "TokaProtectRollback", "rollback"), word("what", false, "TokaProtectRollbackPlayer", "player"),
                CommandParameter.newType("name", CommandParamType.STRING), CommandParameter.newType("time", true, CommandParamType.STRING)});
        rebuiltParams.put("rollbackItemsHere", new CommandParameter[]{word("action", false, "TokaProtectRollback", "rollback"), word("what", false, "TokaProtectRollbackItems", "items"),
                word("where", false, "TokaProtectRollbackItemsHere", "here"), CommandParameter.newType("radius", true, CommandParamType.INT), CommandParameter.newType("time", true, CommandParamType.STRING)});
        rebuiltParams.put("rollbackItemsPlayer", new CommandParameter[]{word("action", false, "TokaProtectRollback", "rollback"), word("what", false, "TokaProtectRollbackItems", "items"),
                word("where", false, "TokaProtectRollbackItemsPlayer", "player"), CommandParameter.newType("name", CommandParamType.STRING), CommandParameter.newType("time", true, CommandParamType.STRING)});
        rebuiltParams.put("rollbackRun", new CommandParameter[]{word("action", false, "TokaProtectRollback", "rollback"), word("what", false, "TokaProtectRollbackRun", "confirm", "cancel")});
        rebuiltParams.put("reset", new CommandParameter[]{word("action", false, "TokaProtectReset", "reset"),
                CommandParameter.newEnum("feature", Arrays.stream(Feature.values()).map(Feature::id).toArray(String[]::new))});
        String[] flagIds = Arrays.stream(Flag.values()).map(Flag::id).toArray(String[]::new);
        rebuiltParams.put("showWorld", new CommandParameter[]{word("action", false, "TokaProtectShow", "show"), word("layer", false, "TokaProtectLayerWorld", "world"), world});
        rebuiltParams.put("showOther", new CommandParameter[]{word("action", false, "TokaProtectShow", "show"), word("layer", false, "TokaProtectLayerOther", "region", "claim"),
                CommandParameter.newType("target", CommandParamType.STRING)});
        rebuiltParams.put("setWorld", new CommandParameter[]{word("action", false, "TokaProtectSet", "set"), word("layer", false, "TokaProtectLayerWorld", "world"), world,
                CommandParameter.newEnum("flag", flagIds), word("value", false, "TokaProtectValue", VALUES), word("force", true, "TokaProtectForce", "enforce")});
        rebuiltParams.put("setOther", new CommandParameter[]{word("action", false, "TokaProtectSet", "set"), word("layer", false, "TokaProtectLayerOther", "region", "claim"),
                CommandParameter.newType("target", CommandParamType.STRING), CommandParameter.newEnum("flag", flagIds), word("value", false, "TokaProtectValue", VALUES),
                word("force", true, "TokaProtectForce", "enforce")});
        rebuiltParams.put("isolate", new CommandParameter[]{word("action", false, "TokaProtectIsolate", "isolate"),
                CommandParameter.newType("player", false, CommandParamType.TARGET), CommandParameter.newType("time", true, CommandParamType.STRING)});
        rebuiltParams.put("unisolate", new CommandParameter[]{word("action", false, "TokaProtectUnisolate", "unisolate"),
                CommandParameter.newType("player", false, CommandParamType.TARGET)});
        rebuiltParams.put("inv", new CommandParameter[]{word("action", false, "TokaProtectInv", "inv"),
                CommandParameter.newType("player", false, CommandParamType.TARGET), word("part", true, "TokaProtectInvPart", "ender")});
        rebuiltParams.put("isolateList", new CommandParameter[]{word("action", false, "TokaProtectIsolate", "isolate"), word("what", false, "TokaProtectIsolateList", "list")});
        setCommandParameters(rebuiltParams);
    }

    private void send(CommandSender sender, String key, Object... args) { sender.sendMessage(plugin.text(sender, key, args)); }

    @Override public boolean execute(CommandSender sender, String label, String[] args) {
        if (!testPermissionSilent(sender)) { send(sender, "cmd.denied"); return true; }
        if (args.length == 0) {
            send(sender,"entry.description");
            send(sender,"entry.help");
            if (sender instanceof cn.nukkit.Player && (plugin.isAdmin(sender))) send(sender,"entry.admin");
            return true;
        }
        String action = args.length == 0 ? (sender instanceof Player && plugin.isAdmin(sender) ? "menu" : "help") : args[0].toLowerCase(Locale.ROOT);
        try {
            switch (action) {
                case "help" -> help.show(sender, args.length > 1 ? Arrays.copyOfRange(args, 1, args.length) : new String[0]);
                case "flags" -> flags(sender);
                case "admin", "menu" -> {
                    admin(sender);
                    if (!(sender instanceof Player player)) throw new IllegalArgumentException("PLAYER_ONLY");
                    if (args.length >= 3 && (args[1].equalsIgnoreCase("region") || args[1].equalsIgnoreCase("world")))
                        plugin.windows().openFlags(player, args[1].toLowerCase(Locale.ROOT), String.join(" ", Arrays.copyOfRange(args, 2, args.length)));
                    else plugin.windows().open(player);
                }
                case "reload" -> { admin(sender); plugin.reloadSettings(); send(sender, "reload.done"); }
                case "info" -> info(sender);
                case "fly" -> fly(sender, args);
                case "outline" -> outline(sender, args);
                case "status" -> { admin(sender); status(sender); }
                case "log" -> { admin(sender); log(sender, args); }
                case "rollback" -> { admin(sender); rollback(sender, args); }
                case "inv" -> { admin(sender); inventory(sender, args); }
                case "isolate" -> { admin(sender); isolate(sender, args); }
                case "unisolate" -> { admin(sender); unisolate(sender, args); }
                case "reset" -> { admin(sender); reset(sender, args); }
                case "show" -> { admin(sender); show(sender, args); }
                case "set" -> { admin(sender); set(sender, args); }
                default -> send(sender, "cmd.usage");
            }
        } catch (SecurityException denied) {
            send(sender, "cmd.denied");
        } catch (IllegalArgumentException | IOException failure) {
            send(sender, "cmd.failed", describe(sender, failure));
        }
        return true;
    }

    private static final Set<String> CODES = Set.of("USAGE", "LOG_OFF", "AUDIT_OFF", "PLAYER_ONLY", "RADIUS", "ROLLBACK_RUNNING", "REGION_UNKNOWN", "WORLD_UNKNOWN",
            "UNKNOWN_FLAG", "UNKNOWN_FEATURE", "LOG_PLAYER_UNKNOWN", "ITEMS_OFF", "TIME_FORMAT",
            "PLAYER_UNSEEN", "ISOLATE_ADMIN");

    /** The reason in words: known codes and number or id mistakes get a sentence, anything else is shown as it is. */
    public String describe(CommandSender sender, Exception failure) {
        String message = String.valueOf(failure.getMessage());
        if (CODES.contains(message)) return plugin.text(sender, "err." + message);
        if (failure instanceof NumberFormatException) return plugin.text(sender, "err.NUMBER");
        if (message.startsWith("Invalid UUID")) return plugin.text(sender, "err.CLAIM_ID");
        return message;
    }

    private String word(CommandSender sender, boolean allowed) { return plugin.text(sender, allowed ? "word.allow" : "word.deny"); }

    private void admin(CommandSender sender) {
        if (!plugin.isAdmin(sender)) throw new SecurityException();
    }

    /** /protect inv &lt;player&gt; [ender]: another player's inventory or ender chest as a chest window. */
    private void inventory(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) throw new IllegalArgumentException("PLAYER_ONLY");
        boolean ender = args.length > 2 && args[args.length - 1].equalsIgnoreCase("ender");
        String name = String.join(" ", Arrays.copyOfRange(args, 1, ender ? args.length - 1 : args.length)).replace("\"", "");
        if (name.isEmpty()) throw new IllegalArgumentException("USAGE");
        String failure = plugin.inventories().open(player, name, ender);
        if (failure != null) send(sender, failure);
    }

    /** /protect outline [on|off]: outlines of the protected areas that follow the player. */
    private void outline(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) throw new IllegalArgumentException("PLAYER_ONLY");
        if (!sender.hasPermission(dev.toka.protect.outline.OutlineShow.PERMISSION)) throw new SecurityException();
        var outlines = plugin.outlines();
        String value = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : outlines.on(player) ? "off" : "on";
        if (!value.equals("on") && !value.equals("off")) throw new IllegalArgumentException("USAGE");
        if (value.equals("on") && !outlines.available()) { send(sender, "outline.missing"); return; }
        outlines.set(player, value.equals("on"));
        send(sender, "outline." + value);
    }

    private void flags(CommandSender sender) {
        send(sender, "flags.title");
        for (Flag flag : Flag.values()) send(sender, "flags.row", flag.id(), word(sender, flag.defaultValue()), plugin.text(sender, "flag." + flag.id()));
    }

    /** Every flag at the sender's feet, and which layer decided it. */
    private void info(CommandSender sender) {
        if (!(sender instanceof Player player)) throw new IllegalArgumentException("PLAYER_ONLY");
        String world = player.getLevel().getFolderName();
        int x = player.getFloorX(), y = player.getFloorY(), z = player.getFloorZ();
        send(sender, "info.title", world, x, y, z);
        for (Flag flag : Flag.values()) {
            var result = plugin.rules().explain(flag, world, x, y, z);
            String source = result.decidedBy().map(layer -> plugin.text(sender, "layer." + layer.kind().name().toLowerCase(Locale.ROOT), shorten(layer))).orElse(plugin.text(sender, "layer.default"));
            send(sender, "info.row", flag.id(), word(sender, result.allowed()), source);
        }
    }

    /** Whether a wider layer set by an administrator keeps the owner from allowing flight here. */
    public static boolean forbidden(FlagTable table, String world, String regionId, String claimId) {
        var wider = new java.util.ArrayList<Layer>(List.of(Layer.world(world)));
        if (regionId != null) wider.add(Layer.region(regionId));
        for (Layer layer : wider)
            if (table.get(layer, Flag.FLY).filter(s -> s.value() == Setting.Value.DENY).isPresent()) return true;
        wider.add(Layer.claim(claimId));
        return wider.stream().anyMatch(layer -> table.get(layer, Flag.FLY).filter(Setting::enforced).isPresent());
    }

    /** /protect fly [on|off]: switches flight for the claim they stand in. An owner needs tokaland.fly.claim; an administrator may do it in any claim. */
    private void fly(CommandSender sender, String[] args) throws IOException {
        if (!(sender instanceof Player player)) throw new IllegalArgumentException("PLAYER_ONLY");
        boolean admin = plugin.isAdmin(sender);
        if (!admin && !sender.hasPermission(CLAIM_FLY)) throw new SecurityException();
        String world = player.getLevel().getFolderName();
        int x = player.getFloorX(), y = player.getFloorY(), z = player.getFloorZ();
        var claims = plugin.places().claimsAt(world, x, y, z);
        var own = claims == null ? List.<String>of() : claims.stream().map(Rules.Claim::id)
                .filter(id -> admin || plugin.places().owns(player.getUniqueId(), id)).toList();
        if (own.isEmpty()) { send(sender, "fly.notOwner"); return; }
        boolean now = plugin.rules().allowed(Flag.FLY, world, x, y, z);
        boolean on = args.length < 2 ? !now : switch (args[1].toLowerCase(Locale.ROOT)) {
            case "on" -> true;
            case "off" -> false;
            default -> throw new IllegalArgumentException("USAGE");
        };
        String region = plugin.places().regionAt(world, x, y, z);
        FlagTable table = plugin.rules().table();
        for (String id : own) {
            var enforced = table.get(Layer.claim(id), Flag.FLY).filter(Setting::enforced).isPresent();
            if (enforced || on && forbidden(table, world, region, id)) { send(sender, "fly.locked"); return; }
        }
        claimFly(sender, own, on ? Setting.Value.ALLOW : Setting.Value.DENY, () -> {
            for (String id : own)
                plugin.info("log.flag", sender.getName(), "claim", id, Flag.FLY.id(), plugin.text(sender, "log.value." + (on ? "allow" : "deny")), "");
            send(sender, on ? "fly.on" : "fly.off");
            if (on && !dev.toka.protect.listener.FlightListener.permitted(player)) send(sender, "fly.noPermission");
        });
    }

    /** Stores claim flight switches in tokaLand, dropping what was stored here; without a tokaLand that keeps them, stores them here. */
    private void claimFly(CommandSender sender, List<String> ids, Setting.Value value, Runnable done) throws IOException {
        if (!plugin.places().storesClaimFly()) {
            saveClaimFly(ids, value);
            done.run();
            return;
        }
        Boolean stored = value == Setting.Value.INHERIT ? null : value == Setting.Value.ALLOW;
        var writes = ids.stream().map(id -> plugin.places().setClaimFly(id, stored)).toArray(CompletableFuture[]::new);
        CompletableFuture.allOf(writes).whenComplete((nothing, error) -> plugin.getServer().getScheduler().scheduleTask(plugin, () -> {
            if (error != null) { send(sender, "cmd.failed", String.valueOf(error.getCause() == null ? error.getMessage() : error.getCause().getMessage())); return; }
            try {
                if (ids.stream().anyMatch(id -> plugin.rules().table().get(Layer.claim(id), Flag.FLY).isPresent())) saveClaimFly(ids, Setting.Value.INHERIT);
                done.run();
            } catch (IOException failure) {
                send(sender, "cmd.failed", describe(sender, failure));
            }
        }));
    }

    private void saveClaimFly(List<String> ids, Setting.Value value) throws IOException {
        FlagTable table = plugin.rules().table();
        for (String id : ids) table = table.with(Layer.claim(id), Flag.FLY, new Setting(value, false));
        plugin.save(table);
    }

    private void status(CommandSender sender) {
        int settings = plugin.rules().table().all().values().stream().mapToInt(Map::size).sum();
        send(sender, "status", plugin.mode().name().toLowerCase(Locale.ROOT), dev.toka.protect.log.Num.group(settings),
                plugin.text(sender, plugin.places().hasRegions() ? "word.yes" : "word.no"), plugin.text(sender, plugin.places().hasClaims() ? "word.yes" : "word.no"));
        for (Feature feature : Feature.values()) {
            var state = plugin.breaker().state(feature);
            String how = !plugin.enabled().contains(feature) ? plugin.text(sender, "feature.off")
                    : state.tripped() ? plugin.text(sender, "feature.tripped", state.lastError()) : plugin.text(sender, "feature.running", state.recentFailures());
            send(sender, "feature.row", feature.id(), how);
        }
    }

    /** /protect log here [radius] [time] [page] | check | player &lt;name&gt; [time] [page] | stats */
    private void log(CommandSender sender, String[] args) {
        if (need(args, 1).equalsIgnoreCase("commands")) { commands(sender, args); return; }
        var view = plugin.logView();
        if (view == null) throw new IllegalArgumentException("LOG_OFF");
        switch (need(args, 1).toLowerCase(Locale.ROOT)) {
            case "stats" -> view.stats(sender);
            case "check" -> {
                Player player = view.requirePlayer(sender);
                send(sender, plugin.inspector().toggle(player) ? "log.checkOn" : "log.checkOff");
            }
            case "here" -> {
                Player player = view.requirePlayer(sender);
                int radius = args.length > 2 ? Integer.parseInt(args[2]) : 5;
                if (radius < 0 || radius > 64) throw new IllegalArgumentException("RADIUS");
                long span = args.length > 3 ? dev.toka.protect.log.TimeSpan.parseMillis(args[3]) : 86_400_000L;
                int page = args.length > 4 ? Integer.parseInt(args[4]) : 1;
                view.show(sender, dev.toka.protect.log.LogStore.Query.at(player.getLevel().getFolderName(), player.getFloorX(), player.getFloorY(), player.getFloorZ(),
                        radius, System.currentTimeMillis() - span, 0, 0), player.getLevel().getFolderName() + " ±" + radius, page);
            }
            case "player" -> {
                java.util.UUID who = view.player(need(args, 2));
                long span = args.length > 3 ? dev.toka.protect.log.TimeSpan.parseMillis(args[3]) : 86_400_000L;
                int page = args.length > 4 ? Integer.parseInt(args[4]) : 1;
                view.show(sender, dev.toka.protect.log.LogStore.Query.byPlayer(who, System.currentTimeMillis() - span, 0, 0), args[2], page);
            }
            default -> throw new IllegalArgumentException("USAGE");
        }
    }

    /** /protect rollback here [radius] [time] | player &lt;name&gt; [time] | items here [radius] [time] | items player &lt;name&gt; [time] | confirm | cancel */
    private void rollback(CommandSender sender, String[] args) {
        var rollback = plugin.rollback();
        if (rollback == null) throw new IllegalArgumentException("LOG_OFF");
        var view = plugin.logView();
        switch (need(args, 1).toLowerCase(Locale.ROOT)) {
            case "confirm" -> rollback.confirm(sender);
            case "cancel" -> rollback.cancel(sender);
            case "items" -> {
                var items = plugin.itemStore();
                if (items == null) throw new IllegalArgumentException("ITEMS_OFF");
                switch (need(args, 2).toLowerCase(Locale.ROOT)) {
                    case "here" -> {
                        Player player = view.requirePlayer(sender);
                        int radius = args.length > 3 ? Integer.parseInt(args[3]) : 5;
                        if (radius < 0 || radius > 64) throw new IllegalArgumentException("RADIUS");
                        long span = args.length > 4 ? dev.toka.protect.log.TimeSpan.parseMillis(args[4]) : 86_400_000L;
                        String world = player.getLevel().getFolderName();
                        rollback.previewItems(sender, dev.toka.protect.log.ItemStore.Query.at(world, player.getFloorX(), player.getFloorY(), player.getFloorZ(),
                                radius, System.currentTimeMillis() - span, 0), world + " ±" + radius);
                    }
                    case "player" -> {
                        java.util.UUID who;
                        try { who = items.playerByName(need(args, 3)).orElseThrow(() -> new IllegalArgumentException("LOG_PLAYER_UNKNOWN")); }
                        catch (java.sql.SQLException failure) { throw new IllegalArgumentException(failure.getClass().getSimpleName()); }
                        long span = args.length > 4 ? dev.toka.protect.log.TimeSpan.parseMillis(args[4]) : 86_400_000L;
                        rollback.previewItems(sender, dev.toka.protect.log.ItemStore.Query.byPlayer(who, System.currentTimeMillis() - span, 0), args[3]);
                    }
                    default -> throw new IllegalArgumentException("USAGE");
                }
            }
            case "here" -> {
                Player player = view.requirePlayer(sender);
                int radius = args.length > 2 ? Integer.parseInt(args[2]) : 5;
                if (radius < 0 || radius > 64) throw new IllegalArgumentException("RADIUS");
                long span = args.length > 3 ? dev.toka.protect.log.TimeSpan.parseMillis(args[3]) : 86_400_000L;
                String world = player.getLevel().getFolderName();
                rollback.preview(sender, dev.toka.protect.log.LogStore.Query.at(world, player.getFloorX(), player.getFloorY(), player.getFloorZ(),
                        radius, System.currentTimeMillis() - span, 0, 0), world + " ±" + radius);
            }
            case "player" -> {
                java.util.UUID who = view.player(need(args, 2));
                long span = args.length > 3 ? dev.toka.protect.log.TimeSpan.parseMillis(args[3]) : 86_400_000L;
                rollback.preview(sender, dev.toka.protect.log.LogStore.Query.byPlayer(who, System.currentTimeMillis() - span, 0, 0), args[2]);
            }
            default -> throw new IllegalArgumentException("USAGE");
        }
    }

    /** /protect log commands [player] [time] [page]: commands and sign text, newest first. */
    private void commands(CommandSender sender, String[] args) {
        var audit = plugin.auditView();
        if (audit == null) throw new IllegalArgumentException("AUDIT_OFF");
        String who = args.length > 2 ? args[2] : "*";
        java.util.UUID actor = null;
        if (!who.equals("*")) {
            Player online = plugin.getServer().getPlayer(who);
            actor = online != null ? online.getUniqueId() : plugin.logView() != null ? plugin.logView().player(who) : null;
            if (actor == null) throw new IllegalArgumentException("LOG_PLAYER_UNKNOWN");
        }
        long span = args.length > 3 ? dev.toka.protect.log.TimeSpan.parseMillis(args[3]) : 86_400_000L;
        int page = args.length > 4 ? Integer.parseInt(args[4]) : 1;
        audit.show(sender, actor, who.equals("*") ? "*" : who, System.currentTimeMillis() - span, page);
    }

    /** /protect isolate &lt;player&gt; [time] | list */
    private void isolate(CommandSender sender, String[] args) throws IOException {
        var isolation = plugin.isolation();
        if (need(args, 1).equalsIgnoreCase("list") && args.length == 2) {
            var entries = isolation.entries();
            if (entries.isEmpty()) { send(sender, "isolate.none"); return; }
            send(sender, "isolate.list", entries.size());
            long now = System.currentTimeMillis();
            for (var entry : entries)
                send(sender, "isolate.row", entry.name(), entry.until() == 0 ? plugin.text(sender, "isolate.untilLifted") : left(entry.until() - now), entry.by());
            return;
        }
        // A last word like 30m, 2h or 7d is the time; names may hold spaces, typed with or without quotes.
        boolean timed = args.length > 2 && args[args.length - 1].toLowerCase(Locale.ROOT).matches("\\d+[smhdw]");
        long span = timed ? TimeSpan.parseMillis(args[args.length - 1]) : 0;
        String name = String.join(" ", Arrays.copyOfRange(args, 1, timed ? args.length - 1 : args.length)).replace("\"", "");
        Player target = plugin.getServer().getPlayerExact(name);
        // Someone who has left can still be named, as long as this server has seen them.
        var id = target != null ? java.util.Optional.of(target.getUniqueId()) : plugin.getServer().lookupName(name);
        if (id.isEmpty()) throw new IllegalArgumentException("PLAYER_UNSEEN");
        if (target != null ? plugin.isAdmin(target) : plugin.getServer().getOfflinePlayer(id.get()).isOp())
            throw new IllegalArgumentException("ISOLATE_ADMIN");
        String known = target != null ? target.getName() : name;
        isolation.add(id.get(), known, timed ? Math.addExact(System.currentTimeMillis(), span) : 0, sender.getName());
        String length = timed ? args[args.length - 1].toLowerCase(Locale.ROOT) : "-";
        plugin.info("log.isolateOn", sender.getName(), known, length);
        if (timed) send(sender, "isolate.timed", known, length);
        else send(sender, "isolate.on", known);
    }

    private void unisolate(CommandSender sender, String[] args) throws IOException {
        need(args, 1);
        String name = String.join(" ", Arrays.copyOfRange(args, 1, args.length)).replace("\"", "");
        String freed = plugin.isolation().remove(name);
        if (freed == null) { send(sender, "isolate.notIsolated", name); return; }
        plugin.info("log.isolateOff", sender.getName(), freed);
        send(sender, "isolate.off", freed);
    }

    private static String left(long millis) {
        long minutes = Math.max(1, (millis + 59_999) / 60_000);
        if (minutes >= 1440) return minutes / 1440 + "d" + minutes % 1440 / 60 + "h";
        return minutes >= 60 ? minutes / 60 + "h" + minutes % 60 + "m" : minutes + "m";
    }

    private void reset(CommandSender sender, String[] args) {
        Feature feature = Feature.byId(need(args, 1)).orElseThrow(() -> new IllegalArgumentException("UNKNOWN_FEATURE"));
        plugin.breaker().reset(feature);
        send(sender, "done");
    }

    private void show(CommandSender sender, String[] args) {
        Layer layer = layer(need(args, 1), need(args, 2));
        var flags = new java.util.EnumMap<Flag, Setting>(Flag.class);
        flags.putAll(plugin.rules().table().all().getOrDefault(layer, Map.of()));
        plugin.rules().setting(layer, Flag.FLY).ifPresent(setting -> flags.put(Flag.FLY, setting));
        send(sender, "show.title", shorten(layer), flags.size());
        flags.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(e ->
                send(sender, "show.row", e.getKey().id(), plugin.text(sender, "log.value." + e.getValue().value().name().toLowerCase(Locale.ROOT)), e.getValue().enforced() ? plugin.text(sender, "show.enforced") : ""));
    }

    private void set(CommandSender sender, String[] args) throws IOException {
        Layer layer = layer(need(args, 1), need(args, 2));
        Flag flag = Flag.byId(need(args, 3)).orElseThrow(() -> new IllegalArgumentException("UNKNOWN_FLAG"));
        Setting.Value value = switch (need(args, 4).toLowerCase(Locale.ROOT)) {
            case "allow" -> Setting.Value.ALLOW;
            case "deny" -> Setting.Value.DENY;
            case "inherit" -> Setting.Value.INHERIT;
            default -> throw new IllegalArgumentException("USAGE");
        };
        boolean enforce = args.length > 5 && args[5].equalsIgnoreCase("enforce");
        // A claim is the narrowest layer, so its flight switch has nothing to enforce against.
        if (flag == Flag.FLY && layer.kind() == Layer.Kind.CLAIM) {
            claimFly(sender, List.of(layer.id()), value, () -> {
                plugin.info("log.flag", sender.getName(), "claim", layer.id(), flag.id(), plugin.text(sender, "log.value." + value.name().toLowerCase(Locale.ROOT)), "");
                send(sender, "done");
            });
            return;
        }
        plugin.save(plugin.rules().table().with(layer, flag, new Setting(value, enforce && value != Setting.Value.INHERIT)));
        plugin.info("log.flag", sender.getName(), layer.kind().name().toLowerCase(Locale.ROOT), layer.id(), flag.id(), plugin.text(sender, "log.value." + value.name().toLowerCase(Locale.ROOT)),
                enforce ? plugin.text(sender, "log.enforced") : "");
        send(sender, "done");
    }

    /** A world by its folder name, a region by name, or a claim by its id. */
    public Layer layer(String kind, String target) {
        return switch (kind.toLowerCase(Locale.ROOT)) {
            case "world" -> {
                if (plugin.getServer().getLevelByName(target) == null) throw new IllegalArgumentException("WORLD_UNKNOWN");
                yield Layer.world(plugin.getServer().getLevelByName(target).getFolderName());
            }
            case "region" -> {
                String id = plugin.places().regionByName(target);
                if (id == null) throw new IllegalArgumentException("REGION_UNKNOWN");
                yield Layer.region(id);
            }
            case "claim" -> Layer.claim(UUID.fromString(target).toString());
            default -> throw new IllegalArgumentException("USAGE");
        };
    }

    private static String shorten(Layer layer) {
        return layer.kind() == Layer.Kind.WORLD ? layer.id() : layer.id().substring(0, Math.min(8, layer.id().length()));
    }

    private static String need(String[] args, int index) {
        if (args.length <= index) throw new IllegalArgumentException("USAGE");
        return args[index];
    }
}
