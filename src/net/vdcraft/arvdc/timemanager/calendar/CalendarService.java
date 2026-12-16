package net.vdcraft.arvdc.timemanager.calendar;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.World;
import org.bukkit.World.Environment;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;

import net.vdcraft.arvdc.timemanager.MainTM;
import net.vdcraft.arvdc.timemanager.cmdplayer.PlayerLangHandler;
import net.vdcraft.arvdc.timemanager.mainclass.CopyFilesHandler;
import net.vdcraft.arvdc.timemanager.mainclass.MsgHandler;
import net.vdcraft.arvdc.timemanager.mainclass.ValuesConverter;
import net.vdcraft.arvdc.timemanager.placeholders.PlaceholdersHandler;

/**
 * In-game calendar: event days on top of the date TimeManager already keeps for every world
 * (the same date as {tm_dd}, {tm_monthname} and {tm_yyyy}).
 *
 * Events live in calendar.yml, which the plugin only reads, so its comments survive. The last
 * date seen in each world goes to calendar-data.yml, so a restart in the middle of an event day
 * does not start the event a second time.
 *
 * Java 8 source level, and every Bukkit call used here exists back to 1.7.
 */
public class CalendarService implements Listener {

	public static final String FILENAME = "calendar.yml";
	private static final String DATAFILENAME = "calendar-data.yml";
	private static final long POLL_TICKS = 100L; // every 5 real seconds
	private static final LocalDate DAY_ZERO = LocalDate.of(1, 1, 1);

	/** One event of calendar.yml. year == 0 means it comes back every year. */
	public static final class CalendarEvent {
		public final String id;
		public final String name;
		public final int year, month, day, length;
		public final String icon;
		public final List<String> description;
		public final List<String> worlds;
		public final boolean announce;
		public final List<String> commands;
		public final List<String> playerCommands;

		CalendarEvent(String id, String name, int year, int month, int day, int length, String icon, List<String> description,
				List<String> worlds, boolean announce, List<String> commands, List<String> playerCommands) {
			this.id = id;
			this.name = name;
			this.year = year;
			this.month = month;
			this.day = day;
			this.length = length;
			this.icon = icon;
			this.description = description;
			this.worlds = worlds;
			this.announce = announce;
			this.commands = commands;
			this.playerCommands = playerCommands;
		}

		public String coloredName() {
			return ChatColor.translateAlternateColorCodes('&', name);
		}

		boolean appliesTo(String world) {
			if (worlds.isEmpty()) return true;
			for (String w : worlds) if (w.equalsIgnoreCase(world)) return true;
			return false;
		}

		/** First day of the occurrence that starts in the given year, or null (Feb 29 in a common year, or a one-off event of another year). */
		LocalDate startIn(int y) {
			if (year != 0 && year != y) return null;
			if (y < 1 || y > 999999) return null;
			try {
				return LocalDate.of(y, month, day);
			} catch (Exception e) {
				return null;
			}
		}

		/** Start of the occurrence running on this date, or null when the event is not on. */
		public LocalDate startOfOccurrenceOn(LocalDate d) {
			for (int y = d.getYear(); y >= d.getYear() - 1 - (length / 366); y--) {
				LocalDate s = startIn(y);
				if (s != null && !d.isBefore(s) && d.isBefore(s.plusDays(length))) return s;
			}
			return null;
		}

		/** First start strictly after this date, or null. */
		LocalDate nextStartAfter(LocalDate d) {
			if (year != 0) {
				LocalDate s = startIn(year);
				return (s != null && s.isAfter(d)) ? s : null;
			}
			for (int y = d.getYear(); y <= d.getYear() + 8; y++) { // 8 years covers Feb 29
				LocalDate s = startIn(y);
				if (s != null && s.isAfter(d)) return s;
			}
			return null;
		}
	}

	/** An event and the day it starts on. */
	public static final class Occurrence {
		public final CalendarEvent event;
		public final LocalDate start;
		Occurrence(CalendarEvent event, LocalDate start) {
			this.event = event;
			this.start = start;
		}
	}

	private File file;
	private File dataFile;
	private YamlConfiguration conf = new YamlConfiguration();
	private final Map<String, CalendarEvent> events = new LinkedHashMap<String, CalendarEvent>();
	private final Map<String, Long> lastDay = new HashMap<String, Long>();
	private int taskId = -1;

	// ========== Loading ========== //

	public void load() {
		MainTM pl = MainTM.getInstance();
		file = new File(pl.getDataFolder(), FILENAME);
		dataFile = new File(pl.getDataFolder(), DATAFILENAME);
		if (!file.exists()) {
			CopyFilesHandler.copy(pl.getResource(FILENAME), file);
			MsgHandler.infoMsg("The " + FILENAME + " file was created.");
		}
		conf = readYaml(file);
		events.clear();
		ConfigurationSection sec = conf.getConfigurationSection("events");
		if (sec != null) {
			for (String id : sec.getKeys(false)) {
				ConfigurationSection e = sec.getConfigurationSection(id);
				if (e == null) continue;
				CalendarEvent ev = parseEvent(id, e);
				if (ev != null) events.put(id.toLowerCase(Locale.ROOT), ev);
			}
		}
		lastDay.clear();
		YamlConfiguration data = dataFile.exists() ? readYaml(dataFile) : new YamlConfiguration();
		ConfigurationSection days = data.getConfigurationSection("last-day");
		if (days != null) for (String w : days.getKeys(false)) lastDay.put(w, days.getLong(w));
		MsgHandler.infoMsg("[calendar] " + events.size() + " event(s) loaded, events " + (runEvents() ? "on" : "off") + ".");
	}

	private CalendarEvent parseEvent(String id, ConfigurationSection e) {
		String date = e.getString("date", "");
		String[] p = date.trim().split("-");
		int y = 0, m, d;
		try {
			if (p.length == 2) {
				m = Integer.parseInt(p[0]);
				d = Integer.parseInt(p[1]);
			} else if (p.length == 3) {
				y = Integer.parseInt(p[0]);
				m = Integer.parseInt(p[1]);
				d = Integer.parseInt(p[2]);
				if (y < 1) throw new NumberFormatException();
			} else throw new NumberFormatException();
			if (m < 1 || m > 12 || d < 1 || d > 31) throw new NumberFormatException();
			if (d > java.time.Month.of(m).maxLength()) throw new NumberFormatException();
		} catch (NumberFormatException ex) {
			MsgHandler.warnMsg("[calendar] Event '" + id + "' skipped: date '" + date + "' is not MM-DD or YYYY-MM-DD.");
			return null;
		}
		int length = Math.max(1, Math.min(366, e.getInt("length", 1)));
		return new CalendarEvent(id, e.getString("name", id), y, m, d, length, e.getString("icon", ""),
				strings(e, "description"), strings(e, "worlds"), e.getBoolean("announce", true),
				strings(e, "commands"), strings(e, "player-commands"));
	}

	private static List<String> strings(ConfigurationSection e, String key) {
		if (e.isList(key)) return e.getStringList(key);
		String one = e.getString(key);
		List<String> out = new ArrayList<String>();
		if (one != null && !one.isEmpty()) out.add(one);
		return out;
	}

	/** Reads a yml file as UTF-8 on every version (old servers would use the system charset). */
	static YamlConfiguration readYaml(File f) {
		YamlConfiguration y = new YamlConfiguration();
		try {
			y.loadFromString(new String(Files.readAllBytes(f.toPath()), Charset.forName("UTF-8")));
		} catch (Exception ex) {
			MsgHandler.errorMsg("[calendar] Could not read " + f.getName() + ": " + ex.getMessage());
		}
		return y;
	}

	static YamlConfiguration readYaml(InputStream in) {
		YamlConfiguration y = new YamlConfiguration();
		if (in == null) return y;
		try {
			ByteArrayOutputStream out = new ByteArrayOutputStream();
			byte[] buf = new byte[8192];
			int n;
			while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
			in.close();
			y.loadFromString(new String(out.toByteArray(), Charset.forName("UTF-8")));
		} catch (Exception ignored) {
		}
		return y;
	}

	private void saveData() {
		YamlConfiguration data = new YamlConfiguration();
		for (Map.Entry<String, Long> e : lastDay.entrySet()) data.set("last-day." + e.getKey(), e.getValue());
		try {
			Writer w = new OutputStreamWriter(new FileOutputStream(dataFile), Charset.forName("UTF-8"));
			try {
				w.write("# Written by TimeManager: the last in-game day seen in each world. Do not edit.\n");
				w.write(data.saveToString());
			} finally {
				w.close();
			}
		} catch (Exception ex) {
			MsgHandler.errorMsg("[calendar] Could not write " + DATAFILENAME + ": " + ex.getMessage());
		}
	}

	// ========== Settings ========== //

	public boolean runEvents() {
		return conf.getBoolean("run-events", false);
	}

	public boolean remindOnJoin() {
		return conf.getBoolean("remind-on-join", true);
	}

	public DayOfWeek firstDayOfWeek() {
		return "sunday".equalsIgnoreCase(conf.getString("week-starts-on", "monday")) ? DayOfWeek.SUNDAY : DayOfWeek.MONDAY;
	}

	public String sound() {
		return conf.getString("sound", "entity.player.levelup");
	}

	public List<CalendarEvent> events() {
		return new ArrayList<CalendarEvent>(events.values());
	}

	public CalendarEvent event(String id) {
		return id == null ? null : events.get(id.toLowerCase(Locale.ROOT));
	}

	/** Worlds the calendar follows: calendar.yml's list, or every overworld of TimeManager's worldsList. */
	public List<String> worlds() {
		List<String> out = new ArrayList<String>();
		List<String> listed = conf.getStringList("worlds");
		if (listed != null && !listed.isEmpty()) {
			for (String w : listed) if (Bukkit.getWorld(w) != null) out.add(Bukkit.getWorld(w).getName());
			return out;
		}
		ConfigurationSection list = MainTM.getInstance().getConfig().getConfigurationSection(MainTM.CF_WORLDSLIST);
		if (list != null) {
			for (String w : list.getKeys(false)) {
				World wo = Bukkit.getWorld(w);
				if (wo != null && wo.getEnvironment() == Environment.NORMAL) out.add(wo.getName());
			}
		}
		return out;
	}

	public boolean follows(String world) {
		for (String w : worlds()) if (w.equalsIgnoreCase(world)) return true;
		return false;
	}

	/** The world a player's calendar shows: their own if the calendar follows it, else the first calendar world. */
	public World worldFor(Player p) {
		if (p != null && follows(p.getWorld().getName())) return p.getWorld();
		List<String> ws = worlds();
		return ws.isEmpty() ? null : Bukkit.getWorld(ws.get(0));
	}

	// ========== Dates ========== //

	public static LocalDate dateOf(long fullTime) {
		return DAY_ZERO.plusDays(ValuesConverter.daysFromTick(fullTime));
	}

	public static LocalDate dateOf(World w) {
		return dateOf(w.getFullTime());
	}

	/** Events running on a date in a world, in calendar.yml order. */
	public List<CalendarEvent> eventsOn(LocalDate d, String world) {
		List<CalendarEvent> out = new ArrayList<CalendarEvent>();
		for (CalendarEvent e : events.values()) {
			if (e.appliesTo(world) && e.startOfOccurrenceOn(d) != null) out.add(e);
		}
		return out;
	}

	/** Upcoming events after a date in a world, soonest first. */
	public List<Occurrence> upcoming(LocalDate after, String world, int max) {
		List<Occurrence> out = new ArrayList<Occurrence>();
		for (CalendarEvent e : events.values()) {
			if (!e.appliesTo(world)) continue;
			LocalDate s = e.nextStartAfter(after);
			if (s != null) out.add(new Occurrence(e, s));
		}
		Collections.sort(out, (a, b) -> a.start.compareTo(b.start));
		return out.size() > max ? new ArrayList<Occurrence>(out.subList(0, max)) : out;
	}

	public static long daysBetween(LocalDate from, LocalDate to) {
		return ChronoUnit.DAYS.between(from, to);
	}

	// ========== Event days ========== //

	public void start() {
		if (taskId != -1) return;
		taskId = Bukkit.getScheduler().scheduleSyncRepeatingTask(MainTM.getInstance(), new Runnable() {
			@Override public void run() {
				poll();
			}
		}, 40L, POLL_TICKS);
	}

	public void stop() {
		if (taskId != -1) {
			Bukkit.getScheduler().cancelTask(taskId);
			taskId = -1;
		}
	}

	private void poll() {
		boolean changed = false;
		for (String name : worlds()) {
			World w = Bukkit.getWorld(name);
			if (w == null) continue;
			long day = ValuesConverter.daysFromTick(w.getFullTime());
			Long prev = lastDay.get(name);
			if (prev != null && prev == day) continue;
			lastDay.put(name, day);
			changed = true;
			// The first time a world is seen there is no "new day" yet: just remember it
			if (prev == null || !runEvents()) continue;
			LocalDate today = DAY_ZERO.plusDays(day);
			LocalDate before = DAY_ZERO.plusDays(prev);
			for (CalendarEvent e : eventsOn(today, name)) {
				LocalDate s = e.startOfOccurrenceOn(today);
				// Still the same occurrence as the day before (day 2 of a longer event, or a world
				// set back a day): it has started already
				if (s.equals(e.startOfOccurrenceOn(before))) continue;
				if (today.equals(s)) fire(e, w);
				else if (e.announce) announce(e, w, false); // the date jumped into the middle of it
			}
		}
		if (changed) saveData();
	}

	/** Starts an event in a world: tells its players and runs its commands. */
	public void fire(CalendarEvent e, World w) {
		MsgHandler.infoMsg("[calendar] " + ChatColor.stripColor(e.coloredName()) + " starts in " + w.getName() + ".");
		if (e.announce) announce(e, w, true);
		String lang = MainTM.getInstance().langConf.getString(MainTM.LG_DEFAULTLANG);
		LocalDate start = startOrToday(e, w);
		for (String cmd : e.commands) dispatch(fill(cmd, e, w, lang, null, start));
		for (Player p : new ArrayList<Player>(w.getPlayers())) {
			for (String cmd : e.playerCommands) dispatch(fill(cmd, e, w, lang, p, start));
		}
	}

	private void announce(CalendarEvent e, World w, boolean withTitle) {
		for (Player p : new ArrayList<Player>(w.getPlayers())) tell(p, e, w, withTitle);
	}

	/** Chat lines (and a title) about an event that is on today. */
	void tell(Player p, CalendarEvent e, World w, boolean withTitle) {
		String lang = PlayerLangHandler.setLangToUse(p);
		String prefix = MainTM.getInstance().langConf.getString(MainTM.LG_LANGUAGES + "." + lang + ".prefix", "&e&l[Time]");
		prefix = ChatColor.translateAlternateColorCodes('&', prefix);
		LocalDate today = dateOf(w);
		LocalDate start = startOrToday(e, w);
		MsgHandler.playerChatMsg(p, prefix, CalendarI18n.s(lang, "today-is", fill(e.coloredName(), e, w, lang, p, start)));
		for (String line : e.description) {
			p.sendMessage(ChatColor.translateAlternateColorCodes('&', fill(line, e, w, lang, p, start)));
		}
		if (withTitle) {
			MsgHandler.playerTitleMsg(p, fill(e.coloredName(), e, w, lang, p, start),
					CalendarI18n.s(lang, "title-subtitle", CalendarI18n.longDate(lang, today)));
			playSound(p);
		}
	}

	private void playSound(Player p) {
		String s = sound();
		if (s == null || s.trim().isEmpty()) return;
		s = s.trim();
		if (MainTM.serverMcVersion != null && MainTM.serverMcVersion < 9.0 && s.equals("entity.player.levelup")) s = "random.levelup";
		try {
			p.playSound(p.getLocation(), s, 1.0f, 1.0f);
		} catch (Throwable ignored) {
		}
	}

	/** First day of the occurrence on today, or today for an event started by hand on another day. */
	private static LocalDate startOrToday(CalendarEvent e, World w) {
		LocalDate today = dateOf(w);
		LocalDate s = e.startOfOccurrenceOn(today);
		return s == null ? today : s;
	}

	/** {event}, {event_id}, {world}, {player}, {year} (the year the occurrence starts in) and the {tm_...} placeholders. */
	static String fill(String txt, CalendarEvent e, World w, String lang, Player p, LocalDate start) {
		String out = txt.replace("{event}", e.coloredName()).replace("{event_id}", e.id).replace("{world}", w.getName())
				.replace("{year}", String.valueOf(start.getYear()));
		if (p != null) out = out.replace("{player}", p.getName());
		if (out.contains("{tm_")) out = PlaceholdersHandler.replaceAllPlaceholders(out, w.getName(), lang, p);
		return out;
	}

	private static void dispatch(String cmd) {
		String c = cmd.startsWith("/") ? cmd.substring(1) : cmd;
		if (c.trim().isEmpty()) return;
		try {
			Bukkit.dispatchCommand(Bukkit.getConsoleSender(), c);
		} catch (Throwable t) {
			MsgHandler.errorMsg("[calendar] Command '" + c + "' failed: " + t);
		}
	}

	// ========== Reminders ========== //

	@EventHandler
	public void onJoin(PlayerJoinEvent e) {
		remindLater(e.getPlayer());
	}

	@EventHandler
	public void onWorldChange(PlayerChangedWorldEvent e) {
		remindLater(e.getPlayer());
	}

	private void remindLater(final Player p) {
		if (!runEvents() || !remindOnJoin()) return;
		Bukkit.getScheduler().scheduleSyncDelayedTask(MainTM.getInstance(), new Runnable() {
			@Override public void run() {
				if (!p.isOnline() || !follows(p.getWorld().getName())) return;
				World w = p.getWorld();
				for (CalendarEvent ev : eventsOn(dateOf(w), w.getName())) {
					if (ev.announce) tell(p, ev, w, false);
				}
			}
		}, 60L);
	}
}
