package pw.mc1800.sg.lingdi;

import io.papermc.paper.event.player.AsyncChatEvent;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

/** 一页菜单：每个格子放图标和点了干什么。领地和地皮的面板共用。 */
final class Panel implements InventoryHolder {

    private final Inventory inv;
    private final Map<Integer, BiConsumer<Player, ClickType>> actions = new HashMap<>();

    Panel(int rows, String title) {
        inv = Bukkit.createInventory(this, rows * 9, text(title));
    }

    @Override
    public Inventory getInventory() {
        return inv;
    }

    static Component text(String s) {
        return LegacyComponentSerializer.legacyAmpersand().deserialize(s).decoration(TextDecoration.ITALIC, false);
    }

    static ItemStack item(Material m, String name, Collection<String> lore) {
        ItemStack it = new ItemStack(m);
        dress(it, name, lore);
        return it;
    }

    private static void dress(ItemStack it, String name, Collection<String> lore) {
        ItemMeta meta = it.getItemMeta();
        meta.displayName(text(name));
        meta.lore(lore.stream().map(s -> text("&f" + s)).toList());
        meta.addItemFlags(ItemFlag.values());
        it.setItemMeta(meta);
    }

    Panel put(int slot, Material m, String name, Collection<String> lore, Consumer<Player> act) {
        return put(slot, item(m, name, lore), act == null ? null : (p, c) -> act.accept(p));
    }

    Panel put(int slot, ItemStack it, BiConsumer<Player, ClickType> act) {
        inv.setItem(slot, it);
        if (act != null) {
            actions.put(slot, act);
        }
        return this;
    }

    Panel head(int slot, OfflinePlayer who, String name, Collection<String> lore, BiConsumer<Player, ClickType> act) {
        ItemStack it = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta sm = (SkullMeta) it.getItemMeta();
        sm.setOwningPlayer(who);
        it.setItemMeta(sm);
        dress(it, name, lore);
        return put(slot, it, act);
    }

    /** 开关按钮：开是绿色，关是红色，一眼看得出来。 */
    Panel toggle(int slot, Material icon, String name, String desc, boolean on, String onText, String offText, Consumer<Player> act) {
        put(slot, icon, (on ? "&a&l" : "&c&l") + name, List.of("&7" + desc, "", on ? "&f现在：&a✔ " + onText : "&f现在：&c✘ " + offText,
                "", "&e▶ 点一下改成「" + (on ? offText : onText) + "」"), act);
        return put(slot + 9, on ? Material.LIME_STAINED_GLASS_PANE : Material.RED_STAINED_GLASS_PANE,
                on ? "&a✔ " + onText : "&c✘ " + offText, List.of(), act);
    }

    /** 底排：返回和关闭，空格填玻璃。 */
    void open(Player p, Consumer<Player> back) {
        int last = inv.getSize() - 9;
        if (back != null) {
            put(last + 3, Material.ARROW, "&e&l返回", List.of(), back);
        }
        put(last + (back != null ? 5 : 4), Material.BARRIER, "&c&l关闭", List.of(), Player::closeInventory);
        ItemStack g = item(Material.GRAY_STAINED_GLASS_PANE, " ", List.of());
        for (int i = 0; i < inv.getSize(); i++) {
            if (inv.getItem(i) == null && (i < 9 || i >= last || i % 9 == 0 || i % 9 == 8)) {
                inv.setItem(i, g);
            }
        }
        p.openInventory(inv);
    }

    // ---------------------------------------------------------------- 常用页

    /** 二次确认。 */
    static void confirm(Player p, String title, List<String> lines, Consumer<Player> yes, Consumer<Player> no) {
        Panel g = new Panel(3, title);
        g.put(4, Material.PAPER, "&e&l确认一下", lines, null);
        g.put(11, Material.LIME_CONCRETE, "&a&l确定", lines, yes);
        g.put(15, Material.RED_CONCRETE, "&c&l算了", List.of("什么都不改"), no);
        g.open(p, no);
    }

    /** 选玩家：列出在线的人，也能打字填不在线的。exclude 里的不列。 */
    static void pick(Player p, String title, Collection<UUID> exclude, BiConsumer<Player, OfflinePlayer> got, Consumer<Player> back) {
        Panel g = new Panel(6, title);
        g.put(4, Material.OAK_SIGN, "&e&l打名字", List.of("人不在线，或者下面没列出来，", "点这里在聊天栏打名字"), q -> ask(q, "请在聊天栏打玩家名字", s -> {
            OfflinePlayer o = known(s);
            if (o == null) {
                say(q, "&c没有找到玩家「" + s + "」，要是进过服的人");
                pick(q, title, exclude, got, back);
            } else if (exclude.contains(o.getUniqueId())) {
                say(q, "&e" + s + " 已经在名单里了，或者就是你自己");
                pick(q, title, exclude, got, back);
            } else {
                got.accept(q, o);
            }
        }, back));
        int i = 0;
        List<Player> on = new ArrayList<>(Bukkit.getOnlinePlayers());
        on.sort(Comparator.comparing(Player::getName, String.CASE_INSENSITIVE_ORDER));
        for (Player o : on) {
            if (exclude.contains(o.getUniqueId()) || !p.canSee(o) || i >= 28) {
                continue;
            }
            g.head(10 + i / 7 * 9 + i % 7, o, "&a" + o.getName(), List.of("&e▶ 点击选这个人"), (q, c) -> got.accept(q, o));
            i++;
        }
        g.open(p, back);
    }

    private static OfflinePlayer known(String name) {
        Player on = Bukkit.getPlayerExact(name);
        return on != null ? on : Bukkit.getOfflinePlayerIfCached(name);
    }

    // ---------------------------------------------------------------- 聊天栏输入

    private record Ask(Consumer<String> got, Consumer<Player> cancel, long until) {
    }

    private static final Map<UUID, Ask> ASKS = new ConcurrentHashMap<>();

    static void say(Player p, String s) {
        p.sendMessage(text("&6[管理] &f" + s));
    }

    /** 关掉菜单等玩家在聊天栏打字，打「取消」或超过 60 秒就作废。打的字别人看不到。 */
    static void ask(Player p, String what, Consumer<String> got, Consumer<Player> cancel) {
        p.closeInventory();
        ASKS.put(p.getUniqueId(), new Ask(got, cancel, System.currentTimeMillis() + 60_000));
        p.sendMessage(text("&6[管理] &e" + what + " &7（60 秒内，别人看不到） ")
                .append(text("&c[取消]").clickEvent(ClickEvent.callback(a -> cancel(p)))));
        p.playSound(p, Sound.BLOCK_NOTE_BLOCK_PLING, 0.6f, 1.4f);
    }

    private static void cancel(Player p) {
        Ask a = ASKS.remove(p.getUniqueId());
        if (a != null) {
            say(p, "&7已取消");
            a.cancel.accept(p);
        }
    }

    static final class Events implements Listener {

        private final LingdiPlugin plugin;

        Events(LingdiPlugin plugin) {
            this.plugin = plugin;
        }

        @EventHandler
        public void onClick(InventoryClickEvent e) {
            if (!(e.getInventory().getHolder(false) instanceof Panel g)) {
                return;
            }
            e.setCancelled(true);
            if (!(e.getWhoClicked() instanceof Player p) || e.getClickedInventory() != e.getInventory() || e.getClick() == ClickType.DOUBLE_CLICK) {
                return;
            }
            BiConsumer<Player, ClickType> act = g.actions.get(e.getRawSlot());
            if (act != null) {
                p.playSound(p, Sound.UI_BUTTON_CLICK, 0.4f, 1.2f);
                ClickType c = e.getClick();
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (p.isOnline() && p.getOpenInventory().getTopInventory().getHolder(false) == g) {
                        act.accept(p, c);
                    }
                });
            }
        }

        @EventHandler
        public void onDrag(InventoryDragEvent e) {
            if (e.getInventory().getHolder(false) instanceof Panel) {
                e.setCancelled(true);
            }
        }

        @EventHandler(priority = EventPriority.LOWEST)
        public void onChat(AsyncChatEvent e) {
            Player p = e.getPlayer();
            Ask a = ASKS.get(p.getUniqueId());
            if (a == null) {
                return;
            }
            if (a.until < System.currentTimeMillis()) {
                ASKS.remove(p.getUniqueId());
                return;
            }
            e.setCancelled(true);
            String s = PlainTextComponentSerializer.plainText().serialize(e.originalMessage()).trim();
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (!p.isOnline()) {
                    return;
                }
                if (s.isEmpty() || s.equals("取消") || s.equalsIgnoreCase("cancel")) {
                    cancel(p);
                } else if (ASKS.remove(p.getUniqueId(), a)) {
                    a.got.accept(s);
                }
            });
        }

        @EventHandler
        public void onQuit(PlayerQuitEvent e) {
            ASKS.remove(e.getPlayer().getUniqueId());
        }
    }
}
