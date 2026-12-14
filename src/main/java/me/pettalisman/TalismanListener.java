package me.pettalisman;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import org.bukkit.attribute.Attribute;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Boss;
import org.bukkit.entity.Dolphin;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Tameable;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

import java.time.Duration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@SuppressWarnings("deprecation")
public final class TalismanListener implements Listener {

    // Sounds (change here if you want different ones)
    private static final Sound TAKE_IN_SOUND = Sound.ENTITY_ENDERMAN_TELEPORT;
    private static final Sound BARK_SOUND = Sound.ENTITY_WOLF_AMBIENT;               // the wolf "bark"
    private static final Sound DOOR_BREAK_SOUND = Sound.ENTITY_ZOMBIE_BREAK_WOODEN_DOOR;
    private static final long DOOR_DELAY_TICKS = 10L;                                // 0.5 seconds

    private static final Particle.DustOptions PURPLE = new Particle.DustOptions(Color.fromRGB(160, 32, 240), 1.4f);

    private final PetTalismanPlugin plugin;
    private final TalismanItem talisman;
    private final Map<UUID, Integer> lastHandledTick = new HashMap<>();
    private final Set<UUID> releasing = new HashSet<>();

    public TalismanListener(PetTalismanPlugin plugin, TalismanItem talisman) {
        this.plugin = plugin;
        this.talisman = talisman;
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        lastHandledTick.remove(event.getPlayer().getUniqueId());
        releasing.remove(event.getPlayer().getUniqueId());
    }

    /** Both hands can fire an event in the same tick, so only handle one per tick. */
    private boolean alreadyHandled(Player player) {
        int now = Bukkit.getCurrentTick();
        Integer last = lastHandledTick.put(player.getUniqueId(), now);
        return last != null && last == now;
    }

    private void message(Player player, String text, NamedTextColor color) {
        player.sendActionBar(Component.text(text, color));
    }

    // ------------------------------------------------------------------
    // Take a pet in: shift + right click a mob
    // ------------------------------------------------------------------

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInteractEntity(PlayerInteractEntityEvent event) {
        Player player = event.getPlayer();
        EquipmentSlot hand = event.getHand();
        ItemStack item = player.getInventory().getItem(hand);

        if (!talisman.isTalisman(item) || !player.isSneaking()) {
            return;
        }
        event.setCancelled(true);
        if (alreadyHandled(player)) {
            return;
        }

        Entity target = event.getRightClicked();
        if (target instanceof Dolphin) {
            cheekyBoy(player);
            return;
        }

        if (talisman.isFull(item)) {
            message(player, "The talisman is already holding a pet.", NamedTextColor.RED);
            return;
        }

        String denied = denyReason(player, target);
        if (denied != null) {
            message(player, denied, NamedTextColor.RED);
            return;
        }

        // Taking a pet in must never destroy the talisman (the pet would be lost)
        if (talisman.remaining(item) <= TalismanItem.COST) {
            message(player, "The talisman is too worn out to take in a pet.", NamedTextColor.RED);
            return;
        }

        takeIn(player, hand, item, (LivingEntity) target);
    }

    /** Big yellow title that fades in and out. */
    private void cheekyBoy(Player player) {
        player.showTitle(Title.title(
                Component.text("Cheeky boy", NamedTextColor.YELLOW),
                Component.empty(),
                Title.Times.times(Duration.ofMillis(500), Duration.ofMillis(2000), Duration.ofMillis(500))));
    }

    private String denyReason(Player player, Entity entity) {
        if (!(entity instanceof LivingEntity) || entity instanceof Player || entity instanceof ArmorStand) {
            return "That can't be held in the talisman.";
        }
        if (entity instanceof Enemy || entity instanceof Boss) {
            return "Hostile mobs can't be held in the talisman.";
        }
        if (entity instanceof Tameable tameable && tameable.isTamed()
                && tameable.getOwnerUniqueId() != null
                && !tameable.getOwnerUniqueId().equals(player.getUniqueId())) {
            return "That's someone else's pet.";
        }
        return null;
    }

    private void takeIn(Player player, EquipmentSlot hand, ItemStack item, LivingEntity mob) {
        // Clean up anything attached to the mob first
        if (mob.isLeashed()) {
            mob.setLeashHolder(null);
        }
        mob.leaveVehicle();
        mob.eject();

        byte[] data;
        try {
            data = Bukkit.getUnsafe().serializeEntity(mob);
        } catch (Exception ex) {
            plugin.getLogger().warning("Could not store " + mob.getType() + ": " + ex.getMessage());
            message(player, "That mob couldn't be stored.", NamedTextColor.RED);
            return;
        }

        World world = mob.getWorld();
        double w = mob.getWidth();
        double h = mob.getHeight();
        Location center = mob.getLocation().add(0, h / 2.0, 0);

        talisman.store(item, mob, data);
        mob.remove();

        // Enderman teleport sound + purple particles where the mob was
        world.playSound(center, TAKE_IN_SOUND, SoundCategory.PLAYERS, 1.0f, 1.0f);
        world.spawnParticle(Particle.PORTAL, center, 60, w / 2, h / 2, w / 2, 0.6);
        world.spawnParticle(Particle.DUST, center, 40, w / 2, h / 2, w / 2, 0, PURPLE);

        if (talisman.damage(item, TalismanItem.COST)) {
            // Can't happen thanks to the check above, but stay safe
            player.getInventory().setItem(hand, null);
        } else {
            player.getInventory().setItem(hand, item);
        }
    }

    // ------------------------------------------------------------------
    // Let the pet out: right click a block
    // ------------------------------------------------------------------

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInteractBlock(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getHand() == null
                || event.getClickedBlock() == null) {
            return;
        }

        Player player = event.getPlayer();
        EquipmentSlot hand = event.getHand();
        ItemStack item = player.getInventory().getItem(hand);
        if (!talisman.isTalisman(item)) {
            return;
        }

        // Don't open chests, doors etc. while using the talisman
        event.setUseInteractedBlock(Event.Result.DENY);
        event.setUseItemInHand(Event.Result.DENY);
        if (alreadyHandled(player)) {
            return;
        }

        if (releasing.contains(player.getUniqueId())) {
            return;
        }
        if (!talisman.isFull(item)) {
            message(player, "Empty - shift + right click a mob to take it in.", NamedTextColor.YELLOW);
            return;
        }
        if (talisman.remaining(item) < TalismanItem.COST) {
            message(player, "The talisman is too worn out to let the pet out.", NamedTextColor.RED);
            return;
        }

        letOut(player, hand, item, event);
    }

    private void letOut(Player player, EquipmentSlot hand, ItemStack item, PlayerInteractEvent event) {
        byte[] data = talisman.getData(item);
        World world = event.getClickedBlock().getWorld();

        Entity pet;
        try {
            pet = Bukkit.getUnsafe().deserializeEntity(data, world, false);
        } catch (Exception ex) {
            plugin.getLogger().warning("Could not restore pet: " + ex.getMessage());
            message(player, "The pet inside could not be restored.", NamedTextColor.RED);
            return;
        }

        Location loc = spawnLocation(event, pet, player);
        if (!hasRoom(pet, loc)) {
            message(player, "No room for the pet here.", NamedTextColor.RED);
            return;
        }

        // Dog bark now; the pet appears with the door break 0.5 seconds later
        UUID id = player.getUniqueId();
        releasing.add(id);
        world.playSound(loc, BARK_SOUND, SoundCategory.PLAYERS, 1.0f, 1.0f);

        new BukkitRunnable() {
            @Override
            public void run() {
                releasing.remove(id);

                // Make sure nothing changed during the delay
                if (!player.isOnline()) {
                    return;
                }
                ItemStack current = player.getInventory().getItem(hand);
                if (!talisman.isTalisman(current) || !talisman.isFull(current)
                        || talisman.remaining(current) < TalismanItem.COST) {
                    return;
                }
                if (!hasRoom(pet, loc)) {
                    message(player, "No room for the pet here.", NamedTextColor.RED);
                    return;
                }

                if (!pet.spawnAt(loc, CreatureSpawnEvent.SpawnReason.CUSTOM)) {
                    message(player, "The pet couldn't be let out here.", NamedTextColor.RED);
                    return;
                }
                pet.setVelocity(new Vector(0, 0, 0));
                pet.setFallDistance(0f);

                // Pets are always fully healed after their time in the talisman
                if (pet instanceof LivingEntity living && living.getAttribute(Attribute.MAX_HEALTH) != null) {
                    living.setHealth(living.getAttribute(Attribute.MAX_HEALTH).getValue());
                }

                world.playSound(loc, DOOR_BREAK_SOUND, SoundCategory.PLAYERS, 1.0f, 1.0f);

                talisman.clear(current);
                if (talisman.damage(current, TalismanItem.COST)) {
                    player.getInventory().setItem(hand, null);
                    player.getWorld().playSound(player.getLocation(), Sound.ENTITY_ITEM_BREAK, SoundCategory.PLAYERS, 1.0f, 1.0f);
                } else {
                    player.getInventory().setItem(hand, current);
                }
            }
        }.runTaskLater(plugin, DOOR_DELAY_TICKS);
    }

    /** Where the pet appears, based on the block face that was clicked. */
    private Location spawnLocation(PlayerInteractEvent event, Entity pet, Player player) {
        Block clicked = event.getClickedBlock();
        BlockFace face = event.getBlockFace();
        double w = pet.getWidth();
        double h = pet.getHeight();
        double x = clicked.getX() + 0.5;
        double z = clicked.getZ() + 0.5;
        double y;

        Location point = event.getInteractionPoint();

        switch (face) {
            case UP -> y = (point != null ? point.getY() : clicked.getY() + 1.0) + 0.001;
            case DOWN -> y = clicked.getY() - h - 0.001;
            default -> {
                // Side of a block: use the block next to it, pushed away from the wall for big mobs
                Block rel = clicked.getRelative(face);
                double push = Math.max(0.0, w / 2.0 - 0.5) + 0.01;
                x = rel.getX() + 0.5 + face.getModX() * push;
                z = rel.getZ() + 0.5 + face.getModZ() * push;
                y = rel.getY() + 0.001;
            }
        }

        Location loc = new Location(clicked.getWorld(), x, y, z);
        loc.setYaw(player.getLocation().getYaw() + 180f); // pet looks at the player
        return loc;
    }

    /**
     * True if the pet fits at loc without being inside a solid block.
     * Blocks with no collision (grass, kelp, flowers, ...) don't count.
     */
    private boolean hasRoom(Entity pet, Location loc) {
        double hw = pet.getWidth() / 2.0;
        double h = pet.getHeight();
        BoundingBox box = new BoundingBox(
                loc.getX() - hw, loc.getY(), loc.getZ() - hw,
                loc.getX() + hw, loc.getY() + h, loc.getZ() + hw);

        World world = loc.getWorld();
        for (int bx = (int) Math.floor(box.getMinX()); bx <= (int) Math.floor(box.getMaxX()); bx++) {
            for (int by = (int) Math.floor(box.getMinY()); by <= (int) Math.floor(box.getMaxY()); by++) {
                for (int bz = (int) Math.floor(box.getMinZ()); bz <= (int) Math.floor(box.getMaxZ()); bz++) {
                    Block block = world.getBlockAt(bx, by, bz);
                    if (block.isPassable()) {
                        continue;
                    }
                    for (BoundingBox part : block.getCollisionShape().getBoundingBoxes()) {
                        if (box.overlaps(part.clone().shift(bx, by, bz))) {
                            return false;
                        }
                    }
                }
            }
        }
        return true;
    }
}
