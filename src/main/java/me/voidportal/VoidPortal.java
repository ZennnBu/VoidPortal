
package me.voidportal;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.entity.Vehicle;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;

import java.io.File;
import java.io.IOException;
import java.util.*;

public final class VoidPortal extends JavaPlugin
        implements CommandExecutor, Listener, TabCompleter {

    private File portalsFile;
    private YamlConfiguration portalsConfig;
    private NamespacedKey selectorKey;
    private NamespacedKey hologramKey;

    private final Map<UUID, Long> cooldowns = new HashMap<>();
    private final Map<UUID, Long> entityTransferCooldowns = new HashMap<>();
    private final Map<UUID, String> selecting = new HashMap<>();
    private final Map<UUID, Location> firstCorners = new HashMap<>();
    private final Set<UUID> teleporting = new HashSet<>();

    private long animationTick = 0L;
    private final Map<UUID, Long> previewTicks = new HashMap<>();
    private final Map<String, TextDisplay> portalHolograms = new HashMap<>();

    private static final List<String> COMMANDS = Arrays.asList(
            "create", "link", "add", "size", "innersize", "remove",
            "setdestination", "list", "reload", "spawn", "glow", "holo", "color", "particles", "sound", "animation", "theme", "protection"
    );

    private static final List<String> COLORS = Arrays.asList(
            "black", "dark_blue", "dark_green", "dark_aqua",
            "dark_red", "dark_purple", "gold", "gray", "dark_gray",
            "blue", "green", "aqua", "red", "light_purple",
            "yellow", "white", "bright_green"
    );

    @Override
    public void onEnable() {
        saveDefaultConfig();

        selectorKey = new NamespacedKey(this, "portal_selector");
        hologramKey = new NamespacedKey(this, "voidportal_hologram");

        portalsFile = new File(getDataFolder(), "portals.yml");
        if (!portalsFile.exists()) {
            try {
                getDataFolder().mkdirs();
                portalsFile.createNewFile();
            } catch (IOException exception) {
                getLogger().severe("Could not create portals.yml!");
                exception.printStackTrace();
            }
        }

        portalsConfig = YamlConfiguration.loadConfiguration(portalsFile);
        migratePortalDefaults();

        if (getCommand("portal") != null) {
            getCommand("portal").setExecutor(this);
            getCommand("portal").setTabCompleter(this);
        }

        Bukkit.getPluginManager().registerEvents(this, this);

        loadHolograms();
        loadPortalHolograms();
        startPortalEffects();
        startPortalDetection();

        getLogger().info("VoidPortal enabled!");
        getLogger().info("Author: AimVortex");
    }

    @Override
    public void onDisable() {
        savePortals();
        cooldowns.clear();
        entityTransferCooldowns.clear();
        selecting.clear();
        firstCorners.clear();
        teleporting.clear();
    }

    private void migratePortalDefaults() {
        ConfigurationSection section = portalsConfig.getConfigurationSection("portals");
        if (section == null) return;
        for (String name : section.getKeys(false)) {
            String base = path(name);
            double oldOuter = portalsConfig.getDouble(base + ".outer-radius", 1.4);
            double oldInner = portalsConfig.getDouble(base + ".inner-radius", 0.65);
            if (oldOuter > 6.0 || oldOuter == 16.0) portalsConfig.set(base + ".outer-radius", 1.4);
            if (oldInner > 1.2 || oldInner == 2.5) portalsConfig.set(base + ".inner-radius", 0.65);
            if (!portalsConfig.contains(base + ".glow-color") || "dark_purple".equalsIgnoreCase(glowColor(name))) {
                portalsConfig.set(base + ".glow-color", "bright_green");
            }
        }
        savePortals();
    }

    private String message(String text) {
        String prefix = getConfig().getString(
                "messages.prefix", "&5&lVoidPortal &8» &r"
        );
        return color(prefix + text);
    }

    private String color(String text) {
        return ChatColor.translateAlternateColorCodes('&', text);
    }

    private void savePortals() {
        try {
            portalsConfig.save(portalsFile);
        } catch (IOException exception) {
            getLogger().severe("Could not save portals.yml!");
            exception.printStackTrace();
        }
    }

    private String path(String name) {
        return "portals." + name;
    }

    private boolean exists(String name) {
        return portalsConfig.contains(path(name));
    }

    private Location portalLocation(String name) {
        return portalsConfig.getLocation(path(name) + ".location");
    }

    private Location destination(String name) {
        return portalsConfig.getLocation(path(name) + ".destination");
    }

    private double outerRadius(String name) {
        return portalsConfig.getDouble(path(name) + ".outer-radius", 1.4);
    }

    private double innerRadius(String name) {
        return portalsConfig.getDouble(path(name) + ".inner-radius", 0.65);
    }

    private String glowColor(String name) {
        return portalsConfig.getString(path(name) + ".glow-color", "bright_green");
    }

    private List<String> portalNames() {
        ConfigurationSection section = portalsConfig.getConfigurationSection("portals");
        if (section == null) return Collections.emptyList();
        return new ArrayList<>(section.getKeys(false));
    }

    private boolean validName(String name) {
        return name != null && name.matches("[a-z0-9_-]+");
    }

    private int portalLimit(UUID uuid) {
        return Math.max(0, portalsConfig.getInt("player-limits." + uuid, 6));
    }

    private int ownedPortalCount(UUID uuid) {
        int count = 0;
        String owner = uuid.toString();
        for (String name : portalNames()) {
            if (owner.equals(portalsConfig.getString(path(name) + ".owner"))) count++;
        }
        return count;
    }

    private boolean ownsPortal(UUID uuid, String name) {
        return uuid.toString().equals(portalsConfig.getString(path(name) + ".owner"));
    }

    private boolean isSelector(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return false;
        return item.getItemMeta().getPersistentDataContainer()
                .has(selectorKey, PersistentDataType.BYTE);
    }

    private ItemStack createSelector() {
        ItemStack axe = new ItemStack(org.bukkit.Material.WOODEN_AXE);
        ItemMeta meta = axe.getItemMeta();

        meta.setDisplayName(color("&d&lVoid Portal Selector"));
        meta.setLore(Arrays.asList(
                color("&7Left-click: First corner"),
                color("&7Right-click: Second corner"),
                color("&5AimVortex")
        ));
        meta.getPersistentDataContainer().set(
                selectorKey, PersistentDataType.BYTE, (byte) 1
        );

        axe.setItemMeta(meta);
        return axe;
    }

    @EventHandler
    public void onSelectorUse(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (!isSelector(event.getItem())) return;

        Action action = event.getAction();
        if (action != Action.LEFT_CLICK_BLOCK
                && action != Action.RIGHT_CLICK_BLOCK) return;

        event.setCancelled(true);

        Player player = event.getPlayer();
        if (!player.hasPermission("voidportal.admin")) {
            player.sendMessage(message("&cYou don't have permission!"));
            return;
        }

        if (event.getClickedBlock() == null) return;

        String name = selecting.get(player.getUniqueId());
        if (name == null) {
            player.sendMessage(message("&cFirst use &f/vportal <name> pset"));
            return;
        }

        Location clicked = event.getClickedBlock().getLocation();

        if (action == Action.LEFT_CLICK_BLOCK) {
            firstCorners.put(player.getUniqueId(), clicked.clone());
            player.sendMessage(message("&aFirst corner selected."));
            player.sendMessage(message("&eNow right-click the opposite corner."));
            return;
        }

        Location first = firstCorners.get(player.getUniqueId());
        if (first == null) {
            player.sendMessage(message("&cLeft-click the first corner first."));
            return;
        }

        if (first.getWorld() == null || clicked.getWorld() == null
                || !first.getWorld().equals(clicked.getWorld())) {
            player.sendMessage(message("&cBoth corners must be in the same world."));
            return;
        }

        Location center = new Location(
                first.getWorld(),
                (first.getBlockX() + clicked.getBlockX()) / 2.0 + 0.5,
                (first.getBlockY() + clicked.getBlockY()) / 2.0 + 0.5,
                (first.getBlockZ() + clicked.getBlockZ()) / 2.0 + 0.5
        );

        portalsConfig.set(path(name) + ".pos1", first);
        portalsConfig.set(path(name) + ".pos2", clicked.clone());
        portalsConfig.set(path(name) + ".location", center);
        savePortals();

        selecting.remove(player.getUniqueId());
        firstCorners.remove(player.getUniqueId());

        player.sendMessage(message("&aPortal area saved for &f" + name));
        player.sendMessage(message("&7Use &f/portal setdestination " + name
                + " &7at the destination."));
        PortalEffect.spawnActivation(center, 5.0);
    }

    private boolean insidePortal(Player player, String name, Location portal) {
        Location first = portalsConfig.getLocation(path(name) + ".pos1");
        Location second = portalsConfig.getLocation(path(name) + ".pos2");
        Location here = player.getLocation();

        if (!player.hasPermission("voidportal.use")) return false;
        if (portal == null || portal.getWorld() == null || !portal.getWorld().equals(here.getWorld())) return false;
        double radius = getConfig().getDouble("portal.activation-radius", 1.65);
        double dx = here.getX() - portal.getX();
        double dz = here.getZ() - portal.getZ();
        double dy = Math.abs(here.getY() - portal.getY());
        return dx * dx + dz * dz <= radius * radius && dy <= 2.2;
    }

    private void loadPortalHolograms() {
        for (String name : portalNames()) {
            Location location = portalLocation(name);
            if (location == null || location.getWorld() == null) continue;
            TextDisplay display = location.getWorld().spawn(location.clone().add(0, 2.5, 0), TextDisplay.class);
            display.setBillboard(Display.Billboard.CENTER);
            display.setShadowed(true);
            display.setSeeThrough(false);
            display.setDefaultBackground(false);
            display.setPersistent(true);
            display.getPersistentDataContainer().set(hologramKey, PersistentDataType.BYTE, (byte) 1);
            portalHolograms.put(name, display);
        }
        new BukkitRunnable() {
            @Override public void run() {
                for (String name : portalNames()) {
                    TextDisplay display = portalHolograms.get(name);
                    Location target = destination(name);
                    if (display == null || !display.isValid()) continue;
                    String info = target == null || target.getWorld() == null
                            ? "&cNot linked" : "&7To: &f" + target.getWorld().getName()
                            + " &8(" + target.getBlockX() + ", " + target.getBlockY() + ", " + target.getBlockZ() + ")";
                    display.setText(color("&a&l" + name + "\n" + info));
                }
            }
        }.runTaskTimer(this, 0L, 20L);
    }

    private boolean insideProtectedArea(Location location, String name) {
        Location first = portalsConfig.getLocation(path(name) + ".pos1");
        Location second = portalsConfig.getLocation(path(name) + ".pos2");
        if (first == null || second == null || first.getWorld() == null || second.getWorld() == null
                || !first.getWorld().equals(location.getWorld())) return false;
        return location.getBlockX() >= Math.min(first.getBlockX(), second.getBlockX())
                && location.getBlockX() <= Math.max(first.getBlockX(), second.getBlockX())
                && location.getBlockY() >= Math.min(first.getBlockY(), second.getBlockY())
                && location.getBlockY() <= Math.max(first.getBlockY(), second.getBlockY())
                && location.getBlockZ() >= Math.min(first.getBlockZ(), second.getBlockZ())
                && location.getBlockZ() <= Math.max(first.getBlockZ(), second.getBlockZ());
    }

    @EventHandler
    public void onProtectedBlockBreak(BlockBreakEvent event) {
        if (event.getPlayer().hasPermission("voidportal.admin")) return;
        for (String name : portalNames()) {
            if (portalsConfig.getBoolean(path(name) + ".protection", true)
                    && insideProtectedArea(event.getBlock().getLocation(), name)) {
                event.setCancelled(true);
                event.getPlayer().sendActionBar(color("&cThis portal is protected."));
                return;
            }
        }
    }

    @EventHandler
    public void onProtectedBlockPlace(BlockPlaceEvent event) {
        if (event.getPlayer().hasPermission("voidportal.admin")) return;
        for (String name : portalNames()) {
            if (portalsConfig.getBoolean(path(name) + ".protection", true)
                    && insideProtectedArea(event.getBlock().getLocation(), name)) {
                event.setCancelled(true);
                event.getPlayer().sendActionBar(color("&cThis portal is protected."));
                return;
            }
        }
    }

    @EventHandler
    public void onProtectedInteraction(PlayerInteractEvent event) {
        if (event.getClickedBlock() == null || event.getPlayer().hasPermission("voidportal.admin")) return;
        for (String name : portalNames()) {
            if (portalsConfig.getBoolean(path(name) + ".protection", true)
                    && insideProtectedArea(event.getClickedBlock().getLocation(), name)) {
                event.setCancelled(true);
                return;
            }
        }
    }

    private void startPortalEffects() {
        new BukkitRunnable() {
            @Override
            public void run() {
                animationTick += 5L;

                if (!getConfig().getBoolean("settings.particle-effect", true)) return;

                for (String name : portalNames()) {
                    Location location = portalLocation(name);
                    if (location == null || location.getWorld() == null) continue;

                    PortalEffect.spawn(
                            location.clone().add(0, 1.0, 0),
                            animationTick,
                            outerRadius(name),
                            innerRadius(name),
                            portalsConfig.getInt(path(name) + ".particle-count", getConfig().getInt("portal.particle-count", 64)),
                            glowColor(name),
                            portalsConfig.getString(path(name) + ".animation", "vortex")
                    );
                }
            }
        }.runTaskTimer(this, 0L, 5L);
    }

    private void startPortalDetection() {
        new BukkitRunnable() {
            @Override
            public void run() {
                for (String name : portalNames()) {
                    Location portal = portalLocation(name);
                    Location target = destination(name);

                    if (portal == null || portal.getWorld() == null) continue;
                    for (Player player : portal.getWorld().getPlayers()) {
                        if (!insidePortal(player, name, portal)) continue;
                        if (target == null || target.getWorld() == null) {
                            player.sendActionBar(color("&cDestination not configured"));
                            continue;
                        }
                        long now = System.currentTimeMillis();
                        long previous = previewTicks.getOrDefault(player.getUniqueId(), 0L);
                        if (now - previous >= 1200L) {
                            previewTicks.put(player.getUniqueId(), now);
                            player.sendActionBar(color("&aPortal: &f" + name + " &8» &e"
                                    + target.getWorld().getName() + " &7(" + target.getBlockX()
                                    + ", " + target.getBlockY() + ", " + target.getBlockZ() + ")"));
                        }
                        beginTeleport(player, target, portal);
                    }

                    // Items, living mobs and vehicles can cross the same portal.
                    if (target != null && target.getWorld() != null) {
                        double radius = Math.max(1.0, outerRadius(name));
                        for (Entity entity : portal.getWorld().getNearbyEntities(portal, radius, 2.2, radius)) {
                            if (entity instanceof Player || entity.isDead()) continue;
                            boolean transferable = entity instanceof Item
                                    ? getConfig().getBoolean("transfers.items", true)
                                    : (entity instanceof LivingEntity || entity instanceof Vehicle)
                                    && getConfig().getBoolean("transfers.entities", true);
                            if (!transferable) continue;
                            if (entity.getLocation().distanceSquared(portal) > radius * radius + 4.0) continue;
                            long now = System.currentTimeMillis();
                            if (now < entityTransferCooldowns.getOrDefault(entity.getUniqueId(), 0L)) continue;
                            Location safe = findSafeDestination(target);
                            if (safe == null) continue;
                            Location arrival = safe.clone().add(0, entity instanceof Item ? 0.25 : 0.05, 0);
                            entityTransferCooldowns.put(entity.getUniqueId(), now + 3000L);
                            entity.teleport(arrival);
                            if (entity instanceof LivingEntity living) living.setFallDistance(0.0F);
                            if (entity instanceof Item item) item.setPickupDelay(10);
                        }
                    }
                }
            }
        }.runTaskTimer(this, 0L, 5L);
    }

    private Location findSafeDestination(Location target) {
        if (target == null || target.getWorld() == null) return null;
        World world = target.getWorld();
        int x = target.getBlockX(), z = target.getBlockZ();
        int startY = Math.max(world.getMinHeight() + 1, Math.min(world.getMaxHeight() - 2, target.getBlockY()));
        for (int radius = 0; radius <= 6; radius++) {
            for (int dx = -radius; dx <= radius; dx++) for (int dz = -radius; dz <= radius; dz++) {
                if (radius > 0 && Math.abs(dx) != radius && Math.abs(dz) != radius) continue;
                for (int dy = 3; dy >= -3; dy--) {
                    int yy = startY + dy;
                    if (yy <= world.getMinHeight() || yy >= world.getMaxHeight() - 1) continue;
                    Block floor = world.getBlockAt(x + dx, yy - 1, z + dz);
                    Block feet = world.getBlockAt(x + dx, yy, z + dz);
                    Block head = world.getBlockAt(x + dx, yy + 1, z + dz);
                    if (floor.getType().isSolid() && !floor.isLiquid() && feet.isPassable() && head.isPassable()
                            && !feet.isLiquid() && !head.isLiquid()
                            && floor.getType() != Material.MAGMA_BLOCK && floor.getType() != Material.CAMPFIRE
                            && floor.getType() != Material.SOUL_CAMPFIRE) {
                        return new Location(world, x + dx + 0.5, yy, z + dz + 0.5, target.getYaw(), target.getPitch());
                    }
                }
            }
        }
        return null;
    }

    private String pathForLocation(Location location) {
        for (String name : portalNames()) {
            Location saved = portalLocation(name);
            if (saved != null && saved.getWorld() != null && saved.getWorld().equals(location.getWorld())
                    && saved.distanceSquared(location) < 0.01) return path(name);
        }
        return "portals.__missing__";
    }

    private double outerRadiusAt(Location location) {
        for (String name : portalNames()) {
            Location saved = portalLocation(name);
            if (saved != null && saved.getWorld() != null && saved.getWorld().equals(location.getWorld())
                    && saved.distanceSquared(location) < 0.01) return outerRadius(name);
        }
        return 1.4;
    }

    private void beginTeleport(Player player, Location target, Location portal) {
        UUID uuid = player.getUniqueId();
        if (teleporting.contains(uuid)) return;

        long until = cooldowns.getOrDefault(uuid, 0L);
        if (System.currentTimeMillis() < until) return;

        teleporting.add(uuid);

        int delay = Math.max(0, getConfig().getInt("settings.teleport-delay", 2));
        Location start = player.getLocation().clone();

        PortalEffect.spawnActivation(portal, 3.0);
        new BukkitRunnable() {
            long ticks = 0;
            @Override public void run() {
                if (ticks >= 40 || !player.isOnline()) { cancel(); return; }
                PortalEffect.spawnOpening(portal.clone().add(0, 1, 0), ticks, outerRadiusAt(portal));
                ticks += 2;
            }
        }.runTaskTimer(this, 0L, 2L);

        if (getConfig().getBoolean("settings.sound-effect", true)
                && portalsConfig.getBoolean(pathForLocation(portal) + ".sound", true)) {
            player.playSound(player.getLocation(), Sound.BLOCK_PORTAL_TRIGGER, 1F, 0.7F);
        }

        new BukkitRunnable() {
            int seconds = delay;

            @Override
            public void run() {
                if (!player.isOnline()) {
                    teleporting.remove(uuid);
                    cancel();
                    return;
                }

                if (getConfig().getBoolean("settings.cancel-on-move", true)
                        && player.getLocation().distanceSquared(start) > 0.25) {
                    player.sendMessage(message("&cTeleport cancelled because you moved!"));
                    teleporting.remove(uuid);
                    cancel();
                    return;
                }

                if (seconds <= 0) {
                    Location safeTarget = findSafeDestination(target);
                    if (safeTarget == null) {
                        player.sendMessage(message("&cNo safe landing spot found. Ask an admin to adjust the destination."));
                        teleporting.remove(uuid);
                        cancel();
                        return;
                    }
                    player.teleport(safeTarget);
                    player.sendMessage(message("&aPortal travel complete!"));
                    cooldowns.put(uuid, System.currentTimeMillis() + 5000L);

                    if (getConfig().getBoolean("settings.sound-effect", true)) {
                        player.playSound(player.getLocation(),
                                Sound.ENTITY_ENDERMAN_TELEPORT, 1F, 0.7F);
                    }

                    teleporting.remove(uuid);
                    cancel();
                    return;
                }

                player.sendActionBar(color("&a&lTeleporting in &f&l" + seconds));
                seconds--;
            }
        }.runTaskTimer(this, 0L, 20L);
    }

    private void removePluginHolograms() {
        portalHolograms.clear();
        for (World world : Bukkit.getWorlds()) {
            for (TextDisplay display : world.getEntitiesByClass(TextDisplay.class)) {
                if (display.getPersistentDataContainer()
                        .has(hologramKey, PersistentDataType.BYTE)) {
                    display.remove();
                }
            }
        }
    }

    private void loadHolograms() {
        removePluginHolograms();

        ConfigurationSection section = portalsConfig.getConfigurationSection("holograms");
        if (section == null) return;

        for (String id : section.getKeys(false)) {
            Location location = section.getLocation(id + ".location");
            String text = section.getString(id + ".text", "");
            if (location != null && location.getWorld() != null) {
                createHologram(location, text);
            }
        }
    }

    private void createHologram(Location location, String text) {
        if (location == null || location.getWorld() == null) return;

        TextDisplay display = location.getWorld().spawn(location, TextDisplay.class);
        display.setText(color(text));
        display.setBillboard(Display.Billboard.CENTER);
        display.setShadowed(true);
        display.setSeeThrough(false);
        display.setDefaultBackground(false);
        display.setPersistent(true);
        display.getPersistentDataContainer().set(
                hologramKey, PersistentDataType.BYTE, (byte) 1
        );
    }

    private void removeHologramConfig() {
        portalsConfig.set("holograms", null);
        savePortals();
        removePluginHolograms();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command,
                             String label, String[] args) {
        if (args.length == 0) {
            if (sender instanceof Player player) sendHelp(player);
            else sender.sendMessage("Usage: /vportal add <player> <amount>");
            return true;
        }

        String rootAction = args[0].toLowerCase(Locale.ROOT);
        if (rootAction.equals("add")) {
            if (!sender.hasPermission("voidportal.admin")) {
                sender.sendMessage(message("&cYou don't have permission!"));
                return true;
            }
            if (args.length < 3) {
                sender.sendMessage(message("&c/vportal add <player> <amount>"));
                return true;
            }
            org.bukkit.OfflinePlayer target = Bukkit.getOfflinePlayer(args[1]);
            if (target.getUniqueId() == null || (!target.hasPlayedBefore() && !target.isOnline())) {
                sender.sendMessage(message("&cPlayer not found. They must have joined the server before."));
                return true;
            }
            int amount;
            try {
                amount = Integer.parseInt(args[2]);
                if (amount <= 0 || amount > 10000) throw new NumberFormatException();
            } catch (NumberFormatException exception) {
                sender.sendMessage(message("&cAmount must be between 1 and 10000."));
                return true;
            }
            String limitPath = "player-limits." + target.getUniqueId();
            int updated = portalLimit(target.getUniqueId()) + amount;
            portalsConfig.set(limitPath, updated);
            savePortals();
            String result = message("&aAdded &f" + amount + " &aportal slots to &f"
                    + target.getName() + "&a. New limit: &f" + updated);
            sender.sendMessage(result);
            if (target.isOnline() && target.getPlayer() != null) {
                target.getPlayer().sendMessage(message("&aYour portal limit increased by &f" + amount
                        + "&a. New limit: &f" + updated));
            }
            return true;
        }

        if (!(sender instanceof Player player)) {
            sender.sendMessage(message("&cThis command must be used in-game."));
            return true;
        }

        if (args.length >= 2 && args[1].equalsIgnoreCase("pset")) {
            if (!sender.hasPermission("voidportal.admin")) {
                sender.sendMessage(message("&cYou don't have permission!"));
                return true;
            }
            String name = args[0].toLowerCase(Locale.ROOT);
            if (!validName(name)) {
                player.sendMessage(message("&cInvalid portal name."));
                return true;
            }

            if (!exists(name)) {
                portalsConfig.set(path(name) + ".location", player.getLocation());
                portalsConfig.set(path(name) + ".outer-radius", 1.4);
                portalsConfig.set(path(name) + ".inner-radius", 0.65);
                portalsConfig.set(path(name) + ".glow-color", "bright_green");
                portalsConfig.set(path(name) + ".protection", true);
                savePortals();
            }

            selecting.put(player.getUniqueId(), name);
            firstCorners.remove(player.getUniqueId());
            player.getInventory().addItem(createSelector());

            player.sendMessage(message("&dVoid Portal Selector received."));
            player.sendMessage(message("&eLeft-click first corner, right-click second."));
            return true;
        }

        String action = args[0].toLowerCase(Locale.ROOT);
        if (!action.equals("create") && !action.equals("link")
                && !player.hasPermission("voidportal.admin")) {
            player.sendMessage(message("&cYou don't have permission!"));
            return true;
        }

        switch (action) {
            case "create" -> {
                if (args.length < 2) {
                    player.sendMessage(message("&c/portal create <name>"));
                    return true;
                }

                String name = args[1].toLowerCase(Locale.ROOT);
                if (!validName(name)) {
                    player.sendMessage(message("&cInvalid portal name."));
                    return true;
                }
                if (exists(name)) {
                    player.sendMessage(message("&cPortal already exists."));
                    return true;
                }

                int limit = portalLimit(player.getUniqueId());
                int current = ownedPortalCount(player.getUniqueId());
                if (!player.hasPermission("voidportal.admin") && current >= limit) {
                    player.sendMessage(message("&cPortal limit reached (&f" + current + "/" + limit
                            + "&c). Ask an admin for more slots."));
                    return true;
                }

                portalsConfig.set(path(name) + ".owner", player.getUniqueId().toString());
                portalsConfig.set(path(name) + ".location", player.getLocation());
                portalsConfig.set(path(name) + ".outer-radius", 1.4);
                portalsConfig.set(path(name) + ".inner-radius", 0.65);
                portalsConfig.set(path(name) + ".glow-color", "bright_green");
                portalsConfig.set(path(name) + ".protection", true);
                savePortals();
                player.sendMessage(message("&aPortal created: &f" + name));
            }

            case "link" -> {
                if (args.length < 3) {
                    player.sendMessage(message("&c/portal link <portal1> <portal2>"));
                    return true;
                }

                String first = args[1].toLowerCase(Locale.ROOT);
                String second = args[2].toLowerCase(Locale.ROOT);

                if (first.equals(second) || !exists(first) || !exists(second)) {
                    player.sendMessage(message("&cChoose two different existing portals."));
                    return true;
                }
                if (!player.hasPermission("voidportal.admin")
                        && (!ownsPortal(player.getUniqueId(), first)
                        || !ownsPortal(player.getUniqueId(), second))) {
                    player.sendMessage(message("&cYou can only link portals you own."));
                    return true;
                }

                Location a = portalLocation(first);
                Location b = portalLocation(second);
                if (a == null || b == null) {
                    player.sendMessage(message("&cPortal location is missing."));
                    return true;
                }

                portalsConfig.set(path(first) + ".destination", b);
                portalsConfig.set(path(second) + ".destination", a);
                savePortals();
                player.sendMessage(message("&aPortals connected: &f" + first + " &7↔ &f" + second));
            }

            case "size", "innersize" -> {
                if (args.length < 3) {
                    player.sendMessage(message("&c/portal " + action + " <name> <radius>"));
                    return true;
                }

                String name = args[1].toLowerCase(Locale.ROOT);
                if (!exists(name)) {
                    player.sendMessage(message("&cPortal not found."));
                    return true;
                }

                double radius;
                try {
                    radius = Double.parseDouble(args[2]);
                } catch (NumberFormatException exception) {
                    player.sendMessage(message("&cRadius must be a number."));
                    return true;
                }

                if (action.equals("size")) {
                    if (radius < 0.8 || radius > 6.0) {
                        player.sendMessage(message("&cOuter radius must be between 0.8 and 6."));
                        return true;
                    }
                    portalsConfig.set(path(name) + ".outer-radius", radius);
                    if (innerRadius(name) >= radius) {
                        portalsConfig.set(path(name) + ".inner-radius", radius - 0.5);
                    }
                } else {
                    if (radius < 0.2 || radius >= outerRadius(name) - 0.15) {
                        player.sendMessage(message("&cInner radius must be at least 0.15 smaller than outer radius."));
                        return true;
                    }
                    portalsConfig.set(path(name) + ".inner-radius", radius);
                }

                savePortals();
                player.sendMessage(message("&aPortal radius updated."));
            }

            case "remove" -> {
                if (args.length < 2) {
                    player.sendMessage(message("&c/portal remove <name>"));
                    return true;
                }

                String name = args[1].toLowerCase(Locale.ROOT);
                if (!exists(name)) {
                    player.sendMessage(message("&cPortal not found."));
                    return true;
                }

                portalsConfig.set(path(name), null);
                savePortals();
                player.sendMessage(message("&cPortal removed: &f" + name));
            }

            case "setdestination" -> {
                if (args.length < 2) {
                    player.sendMessage(message("&c/portal setdestination <name>"));
                    return true;
                }

                String name = args[1].toLowerCase(Locale.ROOT);
                if (!exists(name)) {
                    player.sendMessage(message("&cPortal not found."));
                    return true;
                }

                portalsConfig.set(path(name) + ".destination", player.getLocation());
                savePortals();
                player.sendMessage(message("&aDestination set for &f" + name));
            }

            case "list" -> {
                if (portalNames().isEmpty()) {
                    player.sendMessage(message("&cNo portals created."));
                    return true;
                }

                player.sendMessage(message("&dSaved portals:"));
                for (String name : portalNames()) {
                    player.sendMessage(message("&f- " + name
                            + " &7(outer " + outerRadius(name)
                            + ", inner " + innerRadius(name) + ")"));
                }
            }

            case "reload" -> {
                reloadConfig();
                portalsConfig = YamlConfiguration.loadConfiguration(portalsFile);
                loadHolograms();
                loadPortalHolograms();
                player.sendMessage(message("&aVoidPortal configuration reloaded."));
            }

            case "spawn" -> {
                if (args.length >= 2 && args[1].equalsIgnoreCase("glow")) {
                    String selected = selecting.get(player.getUniqueId());
                    if (selected == null || !exists(selected)) {
                        player.sendMessage(message("&cFirst use &f/vportal <name> pset"));
                        return true;
                    }

                    if (args.length >= 5 && args[2].equalsIgnoreCase("add")
                            && args[3].equalsIgnoreCase("color")) {
                        String selectedColor = args[4].toLowerCase(Locale.ROOT);
                        if (!COLORS.contains(selectedColor)) {
                            player.sendMessage(message("&cAvailable colors: &f"
                                    + String.join(", ", COLORS)));
                            return true;
                        }

                        portalsConfig.set(path(selected) + ".glow-color", selectedColor);
                        savePortals();
                        player.sendMessage(message("&aGlow color set to &f" + selectedColor));
                        return true;
                    }

                    if (args.length >= 3 && args[2].equalsIgnoreCase("remove")) {
                        portalsConfig.set(path(selected) + ".glow-color", null);
                        savePortals();
                        player.sendMessage(message("&aGlow color reset."));
                        return true;
                    }

                    player.sendMessage(message("&e/vportal spawn glow add color <color>"));
                    player.sendMessage(message("&e/vportal spawn glow remove"));
                    return true;
                }

                if (args.length >= 3 && args[1].equalsIgnoreCase("holo")) {
                    if (args[2].equalsIgnoreCase("set")) {
                        if (args.length < 4) {
                            player.sendMessage(message("&c/vportal spawn holo set <text>"));
                            return true;
                        }

                        String text = String.join(" ", Arrays.copyOfRange(args, 3, args.length));
                        removeHologramConfig();
                        Location holoLocation = player.getLocation().clone().add(0, 2.2, 0);

                        portalsConfig.set("holograms.main.location", holoLocation);
                        portalsConfig.set("holograms.main.text", text);
                        savePortals();
                        createHologram(holoLocation, text);

                        player.sendMessage(message("&aHologram created."));
                        return true;
                    }

                    if (args[2].equalsIgnoreCase("remove")) {
                        removeHologramConfig();
                        player.sendMessage(message("&aHologram removed."));
                        return true;
                    }

                    player.sendMessage(message("&e/vportal spawn holo set <text>"));
                    player.sendMessage(message("&e/vportal spawn holo remove"));
                    return true;
                }

                if (args.length >= 3 && args[2].equalsIgnoreCase("pset")) {
                    player.performCommand("vportal " + args[1] + " pset");
                    return true;
                }

                player.sendMessage(message("&c/vportal spawn <name> pset"));
                player.sendMessage(message("&c/vportal spawn holo set <text>"));
            }

            case "theme" -> {
                if (args.length < 3) { player.sendMessage(message("&e/portal theme <name> <rainbow|ice|fire|shadow|nether|end|green>")); return true; }
                String name = args[1].toLowerCase(Locale.ROOT);
                String theme = args[2].toLowerCase(Locale.ROOT);
                if (!exists(name)) { player.sendMessage(message("&cPortal not found.")); return true; }
                if (!Arrays.asList("rainbow", "ice", "fire", "shadow", "nether", "end", "green").contains(theme)) {
                    player.sendMessage(message("&cThemes: rainbow, ice, fire, shadow, nether, end, green")); return true;
                }
                portalsConfig.set(path(name) + ".theme", theme);
                String themeColor = switch (theme) {
                    case "ice" -> "aqua";
                    case "fire" -> "red";
                    case "shadow" -> "dark_purple";
                    case "nether" -> "dark_red";
                    case "end" -> "light_purple";
                    default -> "bright_green";
                };
                portalsConfig.set(path(name) + ".glow-color", themeColor);
                portalsConfig.set(path(name) + ".animation", theme.equals("rainbow") ? "rainbow" : "vortex");
                savePortals();
                player.sendMessage(message("&aTheme set to &f" + theme + " &afor &f" + name));
            }

            case "protection" -> {
                if (args.length < 2) { player.sendMessage(message("&e/portal protection <name> [on|off]")); return true; }
                String name = args[1].toLowerCase(Locale.ROOT);
                if (!exists(name)) { player.sendMessage(message("&cPortal not found.")); return true; }
                boolean enabled = args.length < 3
                        ? !portalsConfig.getBoolean(path(name) + ".protection", true)
                        : args[2].equalsIgnoreCase("on");
                if (args.length >= 3 && !args[2].equalsIgnoreCase("on") && !args[2].equalsIgnoreCase("off")) {
                    player.sendMessage(message("&cUse on/off.")); return true;
                }
                portalsConfig.set(path(name) + ".protection", enabled);
                savePortals();
                player.sendMessage(message("&aProtection " + (enabled ? "enabled" : "disabled") + " for &f" + name));
            }

            case "color", "particles", "sound", "animation" -> {
                if (args.length < 3) { player.sendMessage(message("&e/portal " + action + " <name> <value>")); return true; }
                String name = args[1].toLowerCase(Locale.ROOT);
                if (!exists(name)) { player.sendMessage(message("&cPortal not found.")); return true; }
                String value = args[2].toLowerCase(Locale.ROOT);
                if (action.equals("color")) {
                    if (!COLORS.contains(value)) { player.sendMessage(message("&cInvalid color. Use: " + String.join(", ", COLORS))); return true; }
                    portalsConfig.set(path(name) + ".glow-color", value);
                } else if (action.equals("particles")) {
                    try {
                        int count = Integer.parseInt(value);
                        if (count < 24 || count > 160) throw new NumberFormatException();
                        portalsConfig.set(path(name) + ".particle-count", count);
                    } catch (NumberFormatException ex) { player.sendMessage(message("&cParticle count must be 24-160.")); return true; }
                } else if (action.equals("sound")) {
                    if (!value.equals("on") && !value.equals("off")) { player.sendMessage(message("&cUse on/off.")); return true; }
                    portalsConfig.set(path(name) + ".sound", value.equals("on"));
                } else {
                    if (!Arrays.asList("vortex", "energy", "lightning", "spiral", "galaxy", "rainbow").contains(value)) {
                        player.sendMessage(message("&cStyles: vortex, energy, lightning, spiral, galaxy")); return true;
                    }
                    portalsConfig.set(path(name) + ".animation", value);
                }
                savePortals();
                player.sendMessage(message("&a" + action + " updated for &f" + name));
            }

            case "glow" -> player.sendMessage(message("&eUse /vportal spawn glow add color <color>"));

            case "holo" -> {
                player.sendMessage(message("&e/vportal spawn holo set <text>"));
                player.sendMessage(message("&e/vportal spawn holo remove"));
            }

            default -> sendHelp(player);
        }

        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command,
                                      String alias, String[] args) {
        if (!sender.hasPermission("voidportal.admin")) return Collections.emptyList();

        List<String> suggestions = new ArrayList<>();

        if (args.length == 1) {
            suggestions.addAll(COMMANDS);
            suggestions.addAll(portalNames());
        } else if (args.length == 2) {
            String first = args[0].toLowerCase(Locale.ROOT);
            if (first.equals("link") || first.equals("size")
                    || first.equals("innersize") || first.equals("remove")
                    || first.equals("setdestination")) {
                suggestions.addAll(portalNames());
            } else if (first.equals("spawn")) {
                suggestions.addAll(Arrays.asList("glow", "holo"));
                suggestions.addAll(portalNames());
            } else if (first.equals("add")) {
                for (Player online : Bukkit.getOnlinePlayers()) suggestions.add(online.getName());
            }
        } else if (args.length == 3 && args[0].equalsIgnoreCase("add")) {
            suggestions.addAll(Arrays.asList("1", "2", "4", "6", "10"));
        } else if (args.length == 3 && args[0].equalsIgnoreCase("spawn")) {
            if (args[1].equalsIgnoreCase("glow")) {
                suggestions.addAll(Arrays.asList("add", "remove"));
            } else if (args[1].equalsIgnoreCase("holo")) {
                suggestions.addAll(Arrays.asList("set", "remove"));
            }
        } else if (args.length == 4 && args[0].equalsIgnoreCase("spawn")
                && args[1].equalsIgnoreCase("glow")
                && args[2].equalsIgnoreCase("add")) {
            suggestions.add("color");
        } else if (args.length == 5 && args[0].equalsIgnoreCase("spawn")
                && args[1].equalsIgnoreCase("glow")
                && args[2].equalsIgnoreCase("add")
                && args[3].equalsIgnoreCase("color")) {
            suggestions.addAll(COLORS);
        }

        String input = args[args.length - 1].toLowerCase(Locale.ROOT);
        suggestions.removeIf(s -> !s.toLowerCase(Locale.ROOT).startsWith(input));
        return suggestions;
    }

    private void sendHelp(Player player) {
        player.sendMessage(message("&d&lVoidPortal Commands"));
        player.sendMessage(message("&f/vportal <name> pset"));
        player.sendMessage(message("&f/vportal create <name> &7(6 default slots)"));
        player.sendMessage(message("&f/vportal link <portal1> <portal2>"));
        player.sendMessage(message("&f/vportal add <player> <amount> &7(Admin)"));
        player.sendMessage(message("&f/portal link <portal1> <portal2>"));
        player.sendMessage(message("&f/portal size <name> <radius>"));
        player.sendMessage(message("&f/portal innersize <name> <radius>"));
        player.sendMessage(message("&f/portal setdestination <name>"));
        player.sendMessage(message("&f/portal remove <name>"));
        player.sendMessage(message("&f/portal list"));
        player.sendMessage(message("&f/portal reload"));
        player.sendMessage(message("&f/portal color <name> <color>"));
        player.sendMessage(message("&f/portal particles <name> <24-160>"));
        player.sendMessage(message("&f/portal sound <name> <on|off>"));
        player.sendMessage(message("&f/portal animation <name> <style>"));
        player.sendMessage(message("&f/portal theme <name> <theme>"));
        player.sendMessage(message("&f/portal protection <name> <on|off>"));
        player.sendMessage(message("&f/vportal spawn glow add color <color>"));
        player.sendMessage(message("&f/vportal spawn holo set <text>"));
        player.sendMessage(message("&f/vportal spawn holo remove"));
    }
}
