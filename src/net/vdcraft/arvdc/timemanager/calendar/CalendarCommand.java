package net.vdcraft.arvdc.timemanager.calendar;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

import net.vdcraft.arvdc.timemanager.MainTM;
import net.vdcraft.arvdc.timemanager.calendar.CalendarService.CalendarEvent;
import net.vdcraft.arvdc.timemanager.calendar.CalendarService.Occurrence;
import net.vdcraft.arvdc.timemanager.cmdplayer.PlayerLangHandler;

/**
 * /calendar [world]                        month view, for players
 * /tm calendar                             same, for admins
 * /tm calendar list [world]                today's date and the coming events
 * /tm calendar start <event> [world]       start an event now (to try it out)
 * /tm calendar reload                      re-read calendar.yml
 */
public class CalendarCommand implements TabExecutor {

	public static final List<String> SUBS = Arrays.asList("open", "list", "start", "reload");

	private static CalendarService cal() {
		return MainTM.getInstance().calendarService;
	}

	@Override
	public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
		if (!(sender instanceof Player)) {
			sender.sendMessage("The calendar is for in-game players. From the console use /tm calendar list.");
			return true;
		}
		openFor((Player) sender, args.length > 0 ? args[0] : null);
		return true;
	}

	private static void openFor(Player p, String worldArg) {
		String lang = PlayerLangHandler.setLangToUse(p);
		World w;
		if (worldArg != null) {
			w = Bukkit.getWorld(worldArg);
			if (w == null || !cal().follows(w.getName())) {
				p.sendMessage(CalendarI18n.s(lang, "unknown-world", worldArg));
				return;
			}
		} else w = cal().worldFor(p);
		if (w == null) {
			p.sendMessage(CalendarI18n.s(lang, "no-world"));
			return;
		}
		LocalDate today = CalendarService.dateOf(w);
		CalendarGui.open(p, w, today.getYear(), today.getMonthValue());
	}

	@Override
	public List<String> onTabComplete(CommandSender sender, Command cmd, String label, String[] args) {
		List<String> out = new ArrayList<String>();
		if (args.length == 1) {
			for (String w : cal().worlds()) if (w.toLowerCase().startsWith(args[0].toLowerCase())) out.add(w);
		}
		return out;
	}

	/** /tm calendar ... (args[0] is "calendar") */
	public static void admin(CommandSender sender, String[] args) {
		String sub = args.length > 1 ? args[1].toLowerCase() : "open";
		if (sub.equals("open")) {
			if (sender instanceof Player) openFor((Player) sender, args.length > 2 ? args[2] : null);
			else list(sender, null);
		} else if (sub.equals("list")) {
			list(sender, args.length > 2 ? args[2] : null);
		} else if (sub.equals("reload")) {
			cal().load();
			sender.sendMessage(ChatColor.GREEN + "calendar.yml reloaded: " + cal().events().size() + " event(s), events "
					+ (cal().runEvents() ? "on" : "off (run-events: false)") + ".");
		} else if (sub.equals("start")) {
			if (args.length < 3) {
				sender.sendMessage(ChatColor.RED + "Usage: /tm calendar start <event> [world]");
				return;
			}
			CalendarEvent e = cal().event(args[2]);
			if (e == null) {
				sender.sendMessage(ChatColor.RED + "No event '" + args[2] + "' in calendar.yml.");
				return;
			}
			World w = pickWorld(sender, args.length > 3 ? args[3] : null);
			if (w == null) return;
			cal().fire(e, w);
			sender.sendMessage(ChatColor.GREEN + "Started " + e.coloredName() + ChatColor.GREEN + " in " + w.getName()
					+ " (" + w.getPlayers().size() + " player(s) there).");
		} else {
			sender.sendMessage(ChatColor.RED + "Usage: /tm calendar [open|list|start <event> [world]|reload]");
		}
	}

	private static World pickWorld(CommandSender sender, String name) {
		if (name != null) {
			World w = Bukkit.getWorld(name);
			if (w == null) sender.sendMessage(ChatColor.RED + "No world named '" + name + "'.");
			return w;
		}
		World w = cal().worldFor(sender instanceof Player ? (Player) sender : null);
		if (w == null) sender.sendMessage(ChatColor.RED + "The calendar follows no world: check 'worlds' in calendar.yml.");
		return w;
	}

	private static void list(CommandSender sender, String worldArg) {
		World w = pickWorld(sender, worldArg);
		if (w == null) return;
		String lang = sender instanceof Player ? PlayerLangHandler.setLangToUse(sender)
				: MainTM.getInstance().langConf.getString(MainTM.LG_DEFAULTLANG);
		LocalDate today = CalendarService.dateOf(w);
		sender.sendMessage(ChatColor.GOLD + "" + ChatColor.BOLD + "Calendar of " + w.getName() + ChatColor.GRAY + "  ("
				+ (cal().runEvents() ? ChatColor.GREEN + "events on" : ChatColor.RED + "events off") + ChatColor.GRAY + ")");
		sender.sendMessage(ChatColor.GRAY + "Today: " + ChatColor.WHITE + CalendarI18n.longDate(lang, today));
		for (CalendarEvent e : cal().eventsOn(today, w.getName())) {
			sender.sendMessage(ChatColor.GREEN + "  on now: " + e.coloredName() + ChatColor.DARK_GRAY + " (" + e.id + ")");
		}
		List<Occurrence> next = cal().upcoming(today, w.getName(), 10);
		if (next.isEmpty()) sender.sendMessage(ChatColor.GRAY + "No coming events.");
		for (Occurrence o : next) {
			long days = CalendarService.daysBetween(today, o.start);
			sender.sendMessage(ChatColor.YELLOW + "  " + CalendarI18n.shortDate(lang, o.start) + ChatColor.GRAY + "  "
					+ o.event.coloredName() + ChatColor.DARK_GRAY + " (" + o.event.id + ", in " + days + " day" + (days == 1 ? "" : "s") + ")");
		}
	}

	/** Tab completion after /tm calendar. */
	public static List<String> adminTab(String[] args) {
		List<String> out = new ArrayList<String>();
		List<String> options = new ArrayList<String>();
		if (args.length == 2) options.addAll(SUBS);
		else if (args.length == 3 && args[1].equalsIgnoreCase("start")) for (CalendarEvent e : cal().events()) options.add(e.id);
		else if ((args.length == 3 && (args[1].equalsIgnoreCase("list") || args[1].equalsIgnoreCase("open")))
				|| (args.length == 4 && args[1].equalsIgnoreCase("start"))) options.addAll(cal().worlds());
		String typed = args[args.length - 1].toLowerCase();
		for (String o : options) if (o.toLowerCase().startsWith(typed)) out.add(o);
		return out;
	}
}
