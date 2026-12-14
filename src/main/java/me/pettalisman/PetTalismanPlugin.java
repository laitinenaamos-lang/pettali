package me.pettalisman;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

public final class PetTalismanPlugin extends JavaPlugin {

    private TalismanItem talisman;

    @Override
    public void onEnable() {
        this.talisman = new TalismanItem(this);
        getServer().getPluginManager().registerEvents(new TalismanListener(this, talisman), this);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!command.getName().equalsIgnoreCase("givepettali")) {
            return false;
        }

        Player target;
        if (args.length >= 1) {
            target = getServer().getPlayerExact(args[0]);
            if (target == null) {
                sender.sendMessage(Component.text("Player not found.", NamedTextColor.RED));
                return true;
            }
        } else if (sender instanceof Player self) {
            target = self;
        } else {
            sender.sendMessage(Component.text("Usage: /givepettali <player>", NamedTextColor.RED));
            return true;
        }

        target.getInventory().addItem(talisman.create()).values()
                .forEach(left -> target.getWorld().dropItemNaturally(target.getLocation(), left));
        sender.sendMessage(Component.text("Gave a Pet Talisman to " + target.getName() + ".", NamedTextColor.YELLOW));
        return true;
    }
}
