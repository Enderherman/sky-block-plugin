package pw.mc1800.sg.choujiang;

import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.List;

/** 一个个翻开。奖品在打开之前就已经给了，中途关掉不影响。 */
final class ResultMenu extends Menu {

    private static final int[] SLOTS = {11, 12, 13, 14, 15, 20, 21, 22, 23, 24};

    private final ChoujiangPlugin plugin;
    private final List<ChoujiangPlugin.Result> got;
    private int shown;
    private BukkitTask task;

    ResultMenu(ChoujiangPlugin plugin, List<ChoujiangPlugin.Result> got) {
        super(4, "&0抽到了");
        this.plugin = plugin;
        this.got = got;
    }

    @Override
    void draw(Player p) {
        for (int i = 0; i < got.size(); i++) {
            put(got.size() == 1 ? 13 : SLOTS[i], i < shown ? card(got.get(i)) : Text.icon(Material.GRAY_STAINED_GLASS_PANE, "&7？？？", false, List.of()), null);
        }
        if (shown >= got.size()) {
            put(31, Text.icon(Material.ARROW, "&e回去接着抽", false, List.of()), t -> plugin.later(() -> new MainMenu(plugin).open(p)));
        }
        if (task == null) {
            task = plugin.getServer().getScheduler().runTaskTimer(plugin, () -> next(p), 12, 7);
        }
    }

    private void next(Player p) {
        if (p.getOpenInventory().getTopInventory().getHolder(false) != this || shown >= got.size()) {
            task.cancel();
            return;
        }
        shown++;
        boolean big = got.get(shown - 1).jackpot();
        p.playSound(p, big ? Sound.ENTITY_PLAYER_LEVELUP : Sound.BLOCK_NOTE_BLOCK_CHIME, 0.7f, big ? 1 : 0.8f + shown * 0.08f);
        refresh(p);
    }

    private static ItemStack card(ChoujiangPlugin.Result r) {
        List<String> lore = new ArrayList<>();
        r.prizes().forEach(z -> lore.add("&f· " + z.name()));
        if (r.tickets() > 0) {
            lore.add("&f· &e抽奖券 x" + r.tickets());
        }
        if (r.jackpot()) {
            return Text.icon(r.prizes().isEmpty() ? Material.PAPER : r.prizes().getLast().icon(), "&6&l头奖！", true, lore);
        }
        Prize z = r.prizes().getFirst();
        return Text.icon(z.icon(), z.name(), z.once(), List.of(z.once() ? "&d外观" : "&7盖房方块"));
    }
}
