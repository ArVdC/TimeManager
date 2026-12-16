package net.vdcraft.arvdc.timemanager.calendar;

import java.time.DayOfWeek;
import java.time.LocalDate;

import org.bukkit.ChatColor;
import org.bukkit.configuration.file.YamlConfiguration;

import net.vdcraft.arvdc.timemanager.MainTM;

/**
 * Calendar strings, read from languages.<lang>.calendar.* in lang.yml.
 *
 * A lang.yml written by an older version has no calendar block, and the plugin does not rewrite
 * it, so a missing line falls back to the lang.yml bundled in the jar (same language, then
 * en_US), and only then to the key itself.
 */
public final class CalendarI18n {

	private CalendarI18n() {}

	private static YamlConfiguration bundled;

	private static YamlConfiguration bundled() {
		if (bundled == null) bundled = CalendarService.readYaml(MainTM.getInstance().getResource("lang.yml"));
		return bundled;
	}

	private static String lookup(String lang, String path) {
		String v = null;
		try {
			v = MainTM.getInstance().langConf.getString("languages." + lang + "." + path);
		} catch (Throwable ignored) {
		}
		if (v == null) v = bundled().getString("languages." + lang + "." + path);
		if (v == null && !"en_US".equals(lang)) {
			try {
				v = MainTM.getInstance().langConf.getString("languages.en_US." + path);
			} catch (Throwable ignored) {
			}
			if (v == null) v = bundled().getString("languages.en_US." + path);
		}
		return v;
	}

	/** A calendar line with {0}, {1}... filled in and & colors applied. */
	public static String s(String lang, String key, Object... args) {
		String v = lookup(lang, "calendar." + key);
		if (v == null) v = key;
		if (args != null) {
			for (int i = 0; i < args.length; i++) v = v.replace("{" + i + "}", String.valueOf(args[i]));
		}
		return ChatColor.translateAlternateColorCodes('&', v);
	}

	public static String monthName(String lang, int month) {
		String v = lookup(lang, "months.m" + (month < 10 ? "0" : "") + month);
		return v == null ? String.valueOf(month) : ChatColor.translateAlternateColorCodes('&', v);
	}

	/** lang.yml's days start on Sunday: d01 Sunday, d02 Monday ... d07 Saturday. */
	public static String dayName(String lang, DayOfWeek dow) {
		String v = lookup(lang, "days.d0" + (dow.getValue() % 7 + 1));
		return v == null ? dow.toString() : ChatColor.translateAlternateColorCodes('&', v);
	}

	/** "Monday, December 25, 4" style date, in the order the language writes it. */
	public static String longDate(String lang, LocalDate d) {
		return s(lang, "date-format", d.getDayOfMonth(), monthName(lang, d.getMonthValue()), String.valueOf(d.getYear()),
				dayName(lang, d.getDayOfWeek()));
	}

	/** Same without the year. */
	public static String shortDate(String lang, LocalDate d) {
		return s(lang, "date-format-short", d.getDayOfMonth(), monthName(lang, d.getMonthValue()), dayName(lang, d.getDayOfWeek()));
	}
}
