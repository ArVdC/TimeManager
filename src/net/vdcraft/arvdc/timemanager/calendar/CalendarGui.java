package net.vdcraft.arvdc.timemanager.calendar;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import net.vdcraft.arvdc.timemanager.MainTM;
import net.vdcraft.arvdc.timemanager.calendar.CalendarService.CalendarEvent;
import net.vdcraft.arvdc.timemanager.calendar.CalendarService.Occurrence;
import net.vdcraft.arvdc.timemanager.cmdplayer.PlayerLangHandler;

/**
 * Month view of a world's date. Six weeks of seven days fill columns 1 to 7; the side columns hold
 * previous / next month, the month summary and a jump back to today. Each day is stacked to its
 * own number, today is a clock and an event day shows the event's icon.
 *
 * The holder carries the world and month on display, so no state is kept per player.
 */
public class CalendarGui implements Listener {

	private static final int PREV = 0, NEXT = 8, INFO = 45, TODAY = 53;

	private static final class Holder implements InventoryHolder {
		final String world;
		final int year, month;
		Holder(String world, int year, int month) {
			this.world = world;
			this.year = year;
			this.month = month;
		}
		@Override public Inventory getInventory() { return null; }
	}

	public static void open(Player p, World w, int year, int month) {
		CalendarService cal = MainTM.getInstance().calendarService;
		String lang = PlayerLangHandler.setLangToUse(p);
		LocalDate today = CalendarService.dateOf(w);
		YearMonth ym = YearMonth.of(year, month);

		String title = CalendarI18n.s(lang, "gui-title", CalendarI18n.monthName(lang, month), String.valueOf(year));
		if (title.length() > 32) title = title.substring(0, 32); // longest title 1.8 accepts
		Inventory inv = Bukkit.createInventory(new Holder(w.getName(), year, month), 54, title);

		// Side columns
		ItemStack side = pane(true);
		for (int r = 0; r < 6; r++) {
			inv.setItem(r * 9, side.clone());
			inv.setItem(r * 9 + 8, side.clone());
		}
		if (year > 1 || month > 1) inv.setItem(PREV, item(mat("ARROW"), CalendarI18n.s(lang, "gui-prev"), new ArrayList<String>()));
		inv.setItem(NEXT, item(mat("ARROW"), CalendarI18n.s(lang, "gui-next"), new ArrayList<String>()));

		// Days
		DayOfWeek first = cal.firstDayOfWeek();
		int offset = (ym.atDay(1).getDayOfWeek().getValue() - first.getValue() + 7) % 7;
		ItemStack empty = pane(false);
		List<String> monthEvents = new ArrayList<String>();
		for (int cell = 0; cell < 42; cell++) {
			int slot = (cell / 7) * 9 + 1 + (cell % 7);
			int dayNb = cell - offset + 1;
			if (dayNb < 1 || dayNb > ym.lengthOfMonth()) {
				inv.setItem(slot, empty.clone());
				continue;
			}
			LocalDate d = ym.atDay(dayNb);
			List<CalendarEvent> evs = cal.eventsOn(d, w.getName());
			boolean isToday = d.equals(today);
			List<String> lore = new ArrayList<String>();
			if (isToday) lore.add(CalendarI18n.s(lang, "gui-today-line"));
			for (CalendarEvent e : evs) {
				LocalDate s = e.startOfOccurrenceOn(d);
				lore.add(CalendarI18n.s(lang, "gui-event-line", e.coloredName()));
				for (String l : e.description) lore.add(ChatColor.translateAlternateColorCodes('&', "  " + CalendarService.fill(l, e, w, lang, p, s)));
				if (d.equals(s)) monthEvents.add(CalendarI18n.s(lang, "gui-month-event", dayNb, e.coloredName()));
			}
			Material m;
			if (!evs.isEmpty()) m = icon(evs.get(0).icon);
			else if (isToday) m = mat("CLOCK", "WATCH");
			else m = mat("PAPER");
			ItemStack it = item(m, CalendarI18n.s(lang, "gui-day", dayNb, CalendarI18n.dayName(lang, d.getDayOfWeek())), lore);
			it.setAmount(Math.max(1, Math.min(dayNb, it.getMaxStackSize())));
			if (isToday) glow(it);
			inv.setItem(slot, it);
		}

		// Month summary
		List<String> info = new ArrayList<String>();
		info.add(CalendarI18n.s(lang, "gui-info-world", w.getName()));
		info.add(CalendarI18n.s(lang, "gui-info-today", CalendarI18n.longDate(lang, today)));
		info.add("");
		if (monthEvents.isEmpty()) info.add(CalendarI18n.s(lang, "gui-info-no-events"));
		else {
			info.add(CalendarI18n.s(lang, "gui-info-events"));
			info.addAll(monthEvents);
		}
		List<Occurrence> next = cal.upcoming(today, w.getName(), 1);
		if (!next.isEmpty()) {
			info.add("");
			Occurrence o = next.get(0);
			info.add(CalendarI18n.s(lang, "gui-info-next", o.event.coloredName(), CalendarService.daysBetween(today, o.start)));
		}
		inv.setItem(INFO, item(mat("BOOK"), CalendarI18n.s(lang, "gui-info-title", CalendarI18n.monthName(lang, month), String.valueOf(year)), info));
		if (today.getYear() != year || today.getMonthValue() != month) {
			inv.setItem(TODAY, item(mat("CLOCK", "WATCH"), CalendarI18n.s(lang, "gui-back-today"), new ArrayList<String>()));
		}

		p.openInventory(inv);
	}

	@EventHandler
	public void onClick(InventoryClickEvent e) {
		Inventory top = e.getInventory();
		if (top == null || !(top.getHolder() instanceof Holder)) return;
		e.setCancelled(true);
		if (!(e.getWhoClicked() instanceof Player)) return;
		final Player p = (Player) e.getWhoClicked();
		final Holder h = (Holder) top.getHolder();
		// 1.7 clients keep showing the clicked item on their cursor after a cancelled click
		Bukkit.getScheduler().runTask(MainTM.getInstance(), new Runnable() {
			@Override public void run() { p.updateInventory(); }
		});
		int slot = e.getRawSlot();
		YearMonth target;
		if (slot == PREV && (h.year > 1 || h.month > 1)) target = YearMonth.of(h.year, h.month).minusMonths(1);
		else if (slot == NEXT) target = YearMonth.of(h.year, h.month).plusMonths(1);
		else if (slot == TODAY && top.getItem(TODAY) != null) {
			World w = Bukkit.getWorld(h.world);
			if (w == null) return;
			LocalDate t = CalendarService.dateOf(w);
			target = YearMonth.of(t.getYear(), t.getMonthValue());
		} else return;
		final YearMonth go = target;
		Bukkit.getScheduler().runTask(MainTM.getInstance(), new Runnable() {
			@Override public void run() {
				World w = Bukkit.getWorld(h.world);
				if (w != null && p.isOnline()) open(p, w, go.getYear(), go.getMonthValue());
			}
		});
	}

	@EventHandler
	public void onDrag(InventoryDragEvent e) {
		Inventory top = e.getInventory();
		if (top != null && top.getHolder() instanceof Holder) e.setCancelled(true);
	}

	// ========== Items ========== //

	/** First of these materials the running server knows, or null. */
	private static Material find(String... names) {
		for (String n : names) {
			try {
				return Material.valueOf(n);
			} catch (IllegalArgumentException ignored) {
			}
		}
		return null;
	}

	private static Material mat(String... names) {
		Material m = find(names);
		return m == null ? Material.PAPER : m;
	}

	private static Material icon(String name) {
		Material m = null;
		if (name != null && !name.trim().isEmpty()) {
			String n = name.trim().toUpperCase(java.util.Locale.ROOT).replace("MINECRAFT:", "");
			m = find(n);
		}
		if (m == null) m = find("FIREWORK_ROCKET", "FIREWORK", "CAKE");
		if (m == null) m = Material.PAPER;
		try {
			ItemStack test = new ItemStack(m);
			if (test.getType() == Material.AIR || test.getItemMeta() == null) m = Material.PAPER; // a block with no item form
		} catch (Throwable t) {
			m = Material.PAPER;
		}
		return m;
	}

	@SuppressWarnings("deprecation")
	private static ItemStack pane(boolean dark) {
		Material m = find(dark ? "BLACK_STAINED_GLASS_PANE" : "GRAY_STAINED_GLASS_PANE");
		ItemStack it;
		if (m != null) it = new ItemStack(m);
		else {
			m = find("STAINED_GLASS_PANE", "THIN_GLASS");
			it = new ItemStack(m == null ? Material.PAPER : m);
			if (m != null && m.name().equals("STAINED_GLASS_PANE")) it.setDurability((short) (dark ? 15 : 7));
		}
		ItemMeta meta = it.getItemMeta();
		if (meta != null) {
			meta.setDisplayName(" ");
			it.setItemMeta(meta);
		}
		return it;
	}

	private static ItemStack item(Material m, String name, List<String> lore) {
		ItemStack it = new ItemStack(m);
		ItemMeta meta = it.getItemMeta();
		if (meta != null) {
			meta.setDisplayName(name);
			meta.setLore(lore);
			it.setItemMeta(meta);
		}
		return it;
	}

	private static void glow(ItemStack it) {
		ItemMeta meta = it.getItemMeta();
		if (meta == null) return;
		Enchantment ench = null;
		try { ench = Enchantment.getByName("UNBREAKING"); } catch (Throwable ignored) {}
		if (ench == null) {
			try { ench = Enchantment.getByName("DURABILITY"); } catch (Throwable ignored) {}
		}
		if (ench != null) {
			try { meta.addEnchant(ench, 1, true); } catch (Throwable ignored) {}
		}
		try { meta.addItemFlags(ItemFlag.HIDE_ENCHANTS); } catch (Throwable ignored) {}
		it.setItemMeta(meta);
	}
}
