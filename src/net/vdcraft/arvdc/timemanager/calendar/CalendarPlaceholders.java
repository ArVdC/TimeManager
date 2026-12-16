package net.vdcraft.arvdc.timemanager.calendar;

import java.time.LocalDate;
import java.util.List;

import org.bukkit.World;

import net.vdcraft.arvdc.timemanager.MainTM;
import net.vdcraft.arvdc.timemanager.calendar.CalendarService.CalendarEvent;
import net.vdcraft.arvdc.timemanager.calendar.CalendarService.Occurrence;

/** {tm_event}, {tm_nextevent}, {tm_nextevent_date} and {tm_nextevent_days}. */
public final class CalendarPlaceholders {

	private CalendarPlaceholders() {}

	public static String value(String name, World w, long fullTime, String lang) {
		CalendarService cal = MainTM.getInstance().calendarService;
		if (cal == null || w == null) return "";
		LocalDate today = CalendarService.dateOf(fullTime);
		if (name.equals(MainTM.PH_EVENT)) {
			List<CalendarEvent> now = cal.eventsOn(today, w.getName());
			return now.isEmpty() ? "" : now.get(0).coloredName();
		}
		List<Occurrence> next = cal.upcoming(today, w.getName(), 1);
		if (next.isEmpty()) return name.equals(MainTM.PH_NEXTEVENT) ? CalendarI18n.s(lang, "none") : "";
		Occurrence o = next.get(0);
		if (name.equals(MainTM.PH_NEXTEVENT)) return o.event.coloredName();
		if (name.equals(MainTM.PH_NEXTEVENT_DATE)) return CalendarI18n.shortDate(lang, o.start);
		return String.valueOf(CalendarService.daysBetween(today, o.start));
	}
}
