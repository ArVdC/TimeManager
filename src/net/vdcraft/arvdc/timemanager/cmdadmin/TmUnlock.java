package net.vdcraft.arvdc.timemanager.cmdadmin;

import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;

import net.vdcraft.arvdc.timemanager.MainTM;
import net.vdcraft.arvdc.timemanager.mainclass.LockTimeHandler;
import net.vdcraft.arvdc.timemanager.mainclass.MsgHandler;
import net.vdcraft.arvdc.timemanager.mainclass.SpeedHandler;
import net.vdcraft.arvdc.timemanager.mainclass.SyncHandler;
import net.vdcraft.arvdc.timemanager.mainclass.ValuesConverter;

/**
 * /tm unlock &lt;world&gt;
 *
 * Removes a {@code lock-time} entry from a world and puts back the speeds,
 * sleep and night skip settings it had before the lock. A world locked without
 * a backup (by hand in config.yml, or by an older version) keeps the frozen
 * values, and the admin is told to set the speed again.
 */
public class TmUnlock extends MainTM {

	public static void cmdUnlock(CommandSender sender, String world) {

		// #1. Validate
		if (Bukkit.getWorld(world) == null) {
			MsgHandler.cmdErrorMsg(sender, "§cUnknown world: §e" + world + "§c.", CMD_UNLOCK);
			return;
		}
		if (!MainTM.getInstance().getConfig().getConfigurationSection(CF_WORLDSLIST).getKeys(false).contains(world)) {
			MsgHandler.cmdErrorMsg(sender, "§cUnknown world: §e" + world + "§c.", CMD_UNLOCK);
			return;
		}

		if (!LockTimeHandler.isLocked(world)) {
			MsgHandler.playerAdminMsg(sender, "World §e" + world + "§r has no lock-time set.");
			return;
		}

		// #2. Clear the lock-time key and bring back the world's own settings
		LockTimeHandler.clearLockTime(world);
		boolean restored = LockTimeHandler.restoreAfterUnlock(world);
		ValuesConverter.restrainSpeed(world);
		ValuesConverter.restrainSleep(world);
		ValuesConverter.restrainFirstStartTime(world);
		MainTM.getInstance().saveConfig();

		// #3. Re-apply scheduler / sync so the speed change takes effect
		SyncHandler.worldSync(sender, world, ARG_START);
		SpeedHandler.speedScheduler(world);

		// #4. Notify
		MsgHandler.infoMsg("The world §e" + world + "§r has been unlocked.");
		if (restored) {
			MsgHandler.playerAdminMsg(sender,
					"Unlocked §e" + world + "§r. Its speed, sleep and night skip settings are back to what they were before the lock.");
		} else {
			MsgHandler.playerAdminMsg(sender,
					"Unlocked §e" + world + "§r. Use §e/" + CMD_TM + " " + CMD_SET + " " + CMD_SET_SPEED + "§r and §e/" + CMD_TM + " " + CMD_SET + " " + CMD_SET_SLEEP + "§r to restore normal time flow.");
		}
	}
}
