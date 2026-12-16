package net.vdcraft.arvdc.timemanager.cmdadmin;

import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;

import net.vdcraft.arvdc.timemanager.MainTM;
import net.vdcraft.arvdc.timemanager.mainclass.CfgFileHandler;
import net.vdcraft.arvdc.timemanager.mainclass.CmdsFileHandler;
import net.vdcraft.arvdc.timemanager.mainclass.LgFileHandler;
import net.vdcraft.arvdc.timemanager.mainclass.MsgHandler;
import net.vdcraft.arvdc.timemanager.mainclass.SpeedHandler;
import net.vdcraft.arvdc.timemanager.mainclass.SyncHandler;

public class TmReload extends MainTM {

	/**
	 * CMD /tm reload [all|config|lang|cmds]
	 */
	public static void cmdReload(CommandSender sender, String whatToReload) {

		// 'all' has to fall through every block below, so it can't stop at the first one
		boolean all = whatToReload.equalsIgnoreCase(ARG_ALL);
		boolean reloaded = false;

		// When do reload the config.yml file
		if (all || whatToReload.equalsIgnoreCase(ARG_CONFIG) || whatToReload.equalsIgnoreCase("conf") || whatToReload.equalsIgnoreCase("cfg")) {
			CfgFileHandler.loadConfig(ARG_RE);
			// Re-synchronize only the worlds whose clock follows the server: a reload must not move
			// the time of a freely running world (it would undo a skipped night and jump the clock)
			for (org.bukkit.World w : Bukkit.getServer().getWorlds()) {
				if (followsServerClock(w.getName())) {
					SyncHandler.worldSync(Bukkit.getServer().getConsoleSender(), w.getName());
				}
			}
			// Detect if this world needs to change its speed value
			SpeedHandler.speedScheduler(ARG_ALL);
			// 'config.yml is reloaded' notification
			MsgHandler.playerAdminMsg(sender, cfgFileReloadMsg); // Player final msg (in case)
			MsgHandler.infoMsg(cfgFileReloadMsg); // Console final msg (always)
			reloaded = true;
		}		
		// When do reload the lang.yml file
		if (all || whatToReload.equalsIgnoreCase(ARG_LANG) || whatToReload.equalsIgnoreCase("languages") || whatToReload.equalsIgnoreCase("lg")) {
			LgFileHandler.loadLang(ARG_RE);
			// 'lang.yml is reloaded' notification
			MsgHandler.playerAdminMsg(sender, lgFileReloadMsg); // Player final msg (in case)
			MsgHandler.infoMsg(lgFileReloadMsg); // Console final msg (always)
			reloaded = true;
		}		
		// When do reload the cmds.yml file
		if (all || whatToReload.equalsIgnoreCase(ARG_CMDS) || whatToReload.equalsIgnoreCase("commands") || whatToReload.equalsIgnoreCase("cmd")) {
			CmdsFileHandler.loadCmds(ARG_RE);
			// 'cmds.yml is reloaded' notification
			MsgHandler.playerAdminMsg(sender, cmdsFileReloadMsg); // Player final msg (in case)
			MsgHandler.infoMsg(cmdsFileReloadMsg); // Console final msg (always)
			reloaded = true;
		}		
		// When do reload the calendar.yml file
		if (all || whatToReload.equalsIgnoreCase(CMD_CALENDAR)) {
			MainTM.getInstance().calendarService.load();
			MsgHandler.playerAdminMsg(sender, "The calendar.yml file is reloaded.");
			reloaded = true;
		}
		if (reloaded) return;

		// Else, return an error and help message
		MsgHandler.cmdErrorMsg(sender, wrongYmlMsg, "reload");
	}

	/**
	 * True for a listed world whose time is computed from the server clock: synchronized, realtime
	 * (speed 24) or frozen/locked (speed 0). Those are put back in step after a reload; any other
	 * world keeps the time it has.
	 */
	private static boolean followsServerClock(String world) {
		String base = CF_WORLDSLIST + "." + world + ".";
		if (!MainTM.getInstance().getConfig().contains(base + CF_D_SPEED)) return false; // not a listed world
		if (ARG_TRUE.equalsIgnoreCase(MainTM.getInstance().getConfig().getString(base + CF_SYNC))) return true;
		double day = MainTM.getInstance().getConfig().getDouble(base + CF_D_SPEED);
		double night = MainTM.getInstance().getConfig().getDouble(base + CF_N_SPEED);
		return day == realtimeSpeed || night == realtimeSpeed || (day == 0.0 && night == 0.0);
	}

};