package net.vdcraft.arvdc.timemanager.mainclass;

import org.bukkit.entity.Player;

import net.md_5.bungee.api.ChatMessageType;
import net.md_5.bungee.api.chat.TextComponent;

// Avoid compatibility problems with CraftBukkit when importing some packages from Spigot API
public class HiddenClassHandler extends MsgHandler {

	/** Whether this server can show action bar messages (Spigot's ChatMessageType, 1.8+). Checked once. */
	private static Boolean actionbarSupported;

	public static boolean actionbarSupported() {
		if (actionbarSupported == null) {
			try {
				Class.forName("net.md_5.bungee.api.ChatMessageType");
				Player.Spigot.class.getMethod("sendMessage", ChatMessageType.class, net.md_5.bungee.api.chat.BaseComponent[].class);
				actionbarSupported = true;
			} catch (Throwable e) {
				actionbarSupported = false;
			}
		}
		return actionbarSupported;
	}

	/**
	 * Player action bar msg for Spigot and forks. Returns false (and sends nothing) on servers
	 * without action bars, so the caller can fall back to the chat.
	 */
	public static boolean sendActionbar(Player p, String msg) {
		if (!actionbarSupported()) return false;
		p.spigot().sendMessage(ChatMessageType.ACTION_BAR, TextComponent.fromLegacyText(msg));
		return true;
	}

};
