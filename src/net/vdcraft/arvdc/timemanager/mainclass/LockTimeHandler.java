package net.vdcraft.arvdc.timemanager.mainclass;

import net.vdcraft.arvdc.timemanager.MainTM;

/**
 * Convenience single-key shortcut for locking or speeding up a world.
 *
 * Admins set {@code lock-time:} on a world inside {@code worldsList}, and on
 * config load the plugin translates that single key into the equivalent
 * (start, daySpeed, nightSpeed, firstStartTime) combination that the rest of
 * the plugin already understands. The original {@code lock-time} key stays in
 * the config as the source of truth — the derived values are written back so
 * older parts of the plugin (and human readers) can still see what the world
 * is doing.
 *
 * Supported values:
 * <ul>
 *   <li>{@code noon} / {@code midday} – tick 6000, frozen</li>
 *   <li>{@code dawn} / {@code sunrise} / {@code morning} – tick 0, frozen</li>
 *   <li>{@code dusk} / {@code sunset} / {@code evening} – tick 12000, frozen</li>
 *   <li>{@code day} – tick 1000, frozen</li>
 *   <li>{@code night} – tick 13000, frozen</li>
 *   <li>{@code midnight} – tick 18000, frozen</li>
 *   <li>{@code 0}–{@code 23999} – exact tick, frozen</li>
 *   <li>{@code HH:mm} (e.g. {@code 13:30}) – frozen at the matching tick</li>
 *   <li>{@code realtime} – follow UTC clock (speed = 24.0)</li>
 *   <li>{@code false} / {@code off} / unset – no override</li>
 * </ul>
 */
public class LockTimeHandler extends MainTM {

	/**
	 * If a world has {@code lock-time} set, expand it into the equivalent
	 * speed/start combination and persist the derived values. Called once
	 * per world during {@link CfgFileHandler#loadConfig(String)}.
	 */
	/** True when the world has a real lock-time (an empty, false, off or none value means unlocked). */
	public static boolean isLocked(String world) {
		String raw = MainTM.getInstance().getConfig().getString(CF_WORLDSLIST + "." + world + "." + CF_LOCKTIME);
		return !(raw == null || raw.isEmpty()
				|| raw.equalsIgnoreCase(ARG_FALSE)
				|| raw.equalsIgnoreCase("off")
				|| raw.equalsIgnoreCase("none"));
	}

	public static void applyLockTime(String world) {
		String key = CF_WORLDSLIST + "." + world + "." + CF_LOCKTIME;
		if (!isLocked(world)) return;

		String raw = MainTM.getInstance().getConfig().getString(key);

		String base = CF_WORLDSLIST + "." + world + ".";

		// "realtime" — sync world clock to UTC (24h cycle in 24h real time).
		if (raw.equalsIgnoreCase("realtime")) {
			MainTM.getInstance().getConfig().set(base + CF_D_SPEED, realtimeSpeed);
			MainTM.getInstance().getConfig().set(base + CF_N_SPEED, realtimeSpeed);
			MsgHandler.debugMsg("lock-time on §e" + world + "§b: realtime (speed=24.0).");
			return;
		}

		// Frozen at a specific tick.
		Long tick = ValuesConverter.tickFromString(raw);
		if (tick == null) tick = 6000L; // shouldn't happen — tickFromString never returns null

		MainTM.getInstance().getConfig().set(base + CF_START, tick);
		MainTM.getInstance().getConfig().set(base + CF_D_SPEED, 0.0);
		MainTM.getInstance().getConfig().set(base + CF_N_SPEED, 0.0);
		MainTM.getInstance().getConfig().set(base + CF_FIRSTSTARTTIME, ARG_START);

		MsgHandler.debugMsg("lock-time on §e" + world + "§b: locked at tick " + tick + ".");
	}

	/**
	 * Set or update the lock-time entry for a world at runtime (e.g. from
	 * {@code /tm lock <world> <time>} command). Writes config without saving;
	 * caller should follow with {@code MainTM.getInstance().saveConfig()}.
	 */
	public static void setLockTime(String world, String value) {
		MainTM.getInstance().getConfig().set(
				CF_WORLDSLIST + "." + world + "." + CF_LOCKTIME, value);
		applyLockTime(world);
	}

	/**
	 * Remove lock-time on a world. The settings the lock overwrote come back
	 * through {@link #restoreAfterUnlock(String)}.
	 */
	public static void clearLockTime(String world) {
		MainTM.getInstance().getConfig().set(
				CF_WORLDSLIST + "." + world + "." + CF_LOCKTIME, null);
	}

	/** Where a world's own settings are kept while it is locked. */
	private static final String LOCK_BACKUP = "lock-backup";
	/** What a lock overwrites (or forces through the restrain checks): the speeds, sleep and night skip. */
	private static final String[] LOCK_BACKUP_KEYS = { CF_D_SPEED, CF_N_SPEED, CF_SLEEP, CF_NIGHTSKIP_MODE, CF_FIRSTSTARTTIME };

	/**
	 * Saves the world's speeds, sleep and night skip settings when it gets locked, so
	 * /tm unlock can put them back. Locking a world that is already locked keeps the
	 * first backup, which holds the settings from before any lock.
	 */
	public static void backupBeforeLock(String world) {
		org.bukkit.configuration.file.FileConfiguration c = MainTM.getInstance().getConfig();
		String base = CF_WORLDSLIST + "." + world + ".";
		if (isLocked(world) || c.contains(base + LOCK_BACKUP)) return;
		for (String k : LOCK_BACKUP_KEYS) {
			if (c.contains(base + k)) c.set(base + LOCK_BACKUP + "." + k, c.get(base + k));
		}
	}

	/**
	 * Puts back what {@link #backupBeforeLock(String)} saved and drops the backup.
	 * Returns false when there was none (a world locked by hand in config.yml, or
	 * by a version older than 2.1.6).
	 */
	public static boolean restoreAfterUnlock(String world) {
		org.bukkit.configuration.file.FileConfiguration c = MainTM.getInstance().getConfig();
		String base = CF_WORLDSLIST + "." + world + ".";
		if (!c.isConfigurationSection(base + LOCK_BACKUP)) return false;
		for (String k : LOCK_BACKUP_KEYS) {
			if (c.contains(base + LOCK_BACKUP + "." + k)) c.set(base + k, c.get(base + LOCK_BACKUP + "." + k));
		}
		c.set(base + LOCK_BACKUP, null);
		return true;
	}
}
