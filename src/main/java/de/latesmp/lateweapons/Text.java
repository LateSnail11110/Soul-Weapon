package de.latesmp.lateweapons;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.command.CommandSender;

import java.util.ArrayList;
import java.util.List;

/** All player-visible text comes from config.yml (MiniMessage). */
public final class Text {
    private final LateWeapons plugin;

    public Text(LateWeapons plugin) { this.plugin = plugin; }

    public String raw(String path) {
        return plugin.getConfig().getString(path, "<red>Fehlt in config.yml: " + path);
    }

    /** pairs: name, value, name, value ... Values are inserted literally. */
    public Component parse(String text, Object... pairs) {
        List<TagResolver> resolvers = new ArrayList<>();
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            Object v = pairs[i + 1];
            resolvers.add(v instanceof Component c
                    ? Placeholder.component((String) pairs[i], c)
                    : Placeholder.unparsed((String) pairs[i], String.valueOf(v)));
        }
        return MiniMessage.miniMessage().deserialize(text, TagResolver.resolver(resolvers))
                .decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }

    public Component msg(String key, Object... pairs) { return parse(raw("messages." + key), pairs); }

    public void send(CommandSender to, String key, Object... pairs) {
        to.sendMessage(parse(raw("messages.prefix")).append(msg(key, pairs)));
    }

    public List<Component> lines(String key, Object... pairs) {
        List<Component> out = new ArrayList<>();
        for (String line : plugin.getConfig().getStringList("messages." + key)) out.add(parse(line, pairs));
        return out;
    }
}
