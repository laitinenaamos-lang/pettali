package me.pettalisman;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.components.CustomModelDataComponent;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import java.util.List;

/**
 * Builds the Pet Talisman item and reads/writes the pet stored inside it.
 *
 * Base item + model match "blue_talisman" in SantPack2:
 * warped_fungus_on_a_stick, custom_model_data float 203.
 */
public final class TalismanItem {

    public static final Material BASE_MATERIAL = Material.WARPED_FUNGUS_ON_A_STICK;
    public static final float CUSTOM_MODEL_DATA = 203f; // blue_talisman in the pack
    public static final int MAX_DURABILITY = 100;
    public static final int COST = 5; // durability used per take-in and per let-out

    private final NamespacedKey markerKey;
    private final NamespacedKey dataKey;
    private final NamespacedKey typeKey;
    private final NamespacedKey nameKey;

    public TalismanItem(Plugin plugin) {
        this.markerKey = new NamespacedKey(plugin, "pet_talisman");
        this.dataKey = new NamespacedKey(plugin, "pet_data");
        this.typeKey = new NamespacedKey(plugin, "pet_type");
        this.nameKey = new NamespacedKey(plugin, "pet_name");
    }

    public ItemStack create() {
        ItemStack item = new ItemStack(BASE_MATERIAL);
        ItemMeta meta = item.getItemMeta();

        // Yellow + bold name
        meta.displayName(Component.text("Pet Talisman")
                .color(NamedTextColor.YELLOW)
                .decoration(TextDecoration.BOLD, true)
                .decoration(TextDecoration.ITALIC, false));

        // Texture: blue_talisman (custom_model_data 203)
        CustomModelDataComponent cmd = meta.getCustomModelDataComponent();
        cmd.setFloats(List.of(CUSTOM_MODEL_DATA));
        meta.setCustomModelDataComponent(cmd);

        // 100 durability, shown as the normal vanilla durability bar
        if (meta instanceof Damageable damageable) {
            damageable.setMaxDamage(MAX_DURABILITY);
            damageable.setDamage(0);
        }

        meta.getPersistentDataContainer().set(markerKey, PersistentDataType.BYTE, (byte) 1);
        applyLore(meta);
        item.setItemMeta(meta);
        return item;
    }

    public boolean isTalisman(ItemStack item) {
        if (item == null || item.getType() != BASE_MATERIAL || !item.hasItemMeta()) {
            return false;
        }
        return item.getItemMeta().getPersistentDataContainer().has(markerKey, PersistentDataType.BYTE);
    }

    public boolean isFull(ItemStack item) {
        return item.getItemMeta().getPersistentDataContainer().has(dataKey, PersistentDataType.BYTE_ARRAY);
    }

    public byte[] getData(ItemStack item) {
        return item.getItemMeta().getPersistentDataContainer().get(dataKey, PersistentDataType.BYTE_ARRAY);
    }

    public int remaining(ItemStack item) {
        if (item.getItemMeta() instanceof Damageable damageable) {
            return MAX_DURABILITY - damageable.getDamage();
        }
        return MAX_DURABILITY;
    }

    /** Put a pet inside the talisman. */
    public void store(ItemStack item, LivingEntity mob, byte[] data) {
        ItemMeta meta = item.getItemMeta();
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        pdc.set(dataKey, PersistentDataType.BYTE_ARRAY, data);
        pdc.set(typeKey, PersistentDataType.STRING, mob.getType().getKey().toString());
        if (mob.customName() != null) {
            pdc.set(nameKey, PersistentDataType.STRING,
                    PlainTextComponentSerializer.plainText().serialize(mob.customName()));
        } else {
            pdc.remove(nameKey);
        }
        applyLore(meta);
        item.setItemMeta(meta);
    }

    /** Empty the talisman. */
    public void clear(ItemStack item) {
        ItemMeta meta = item.getItemMeta();
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        pdc.remove(dataKey);
        pdc.remove(typeKey);
        pdc.remove(nameKey);
        applyLore(meta);
        item.setItemMeta(meta);
    }

    /** Uses durability. Returns true if the talisman is now fully used up. */
    public boolean damage(ItemStack item, int amount) {
        ItemMeta meta = item.getItemMeta();
        if (!(meta instanceof Damageable damageable)) {
            return false;
        }
        int newDamage = damageable.getDamage() + amount;
        damageable.setDamage(Math.min(newDamage, MAX_DURABILITY));
        item.setItemMeta(meta);
        return newDamage >= MAX_DURABILITY;
    }

    /** Yellow, not bold: "Empty" or "Full, holding <mob>". */
    private void applyLore(ItemMeta meta) {
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        Component line;

        if (pdc.has(dataKey, PersistentDataType.BYTE_ARRAY)) {
            String customName = pdc.get(nameKey, PersistentDataType.STRING);
            Component petName;
            if (customName != null && !customName.isEmpty()) {
                petName = Component.text(customName);
            } else {
                petName = Component.text("a pet");
                String typeString = pdc.get(typeKey, PersistentDataType.STRING);
                NamespacedKey key = typeString == null ? null : NamespacedKey.fromString(typeString);
                EntityType type = key == null ? null : Registry.ENTITY_TYPE.get(key);
                if (type != null) {
                    petName = Component.translatable(type.translationKey());
                }
            }
            line = Component.text("Full, holding ").append(petName);
        } else {
            line = Component.text("Empty");
        }

        line = line.color(NamedTextColor.YELLOW)
                .decoration(TextDecoration.BOLD, false)
                .decoration(TextDecoration.ITALIC, false);
        meta.lore(List.of(line));
    }
}
