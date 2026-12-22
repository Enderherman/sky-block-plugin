package pw.mc1800.sg.board;

import java.io.File;
import java.io.IOException;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.Sign;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Directional;
import org.bukkit.block.sign.Side;
import org.bukkit.block.sign.SignSide;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.TextDisplay;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

/** 告示亭墙上的 24 块牌子和下面的小字：位置来自 slots.yml，内容来自内存里的租约。只在主线程用。 */
final class Signs {

    /** 一块牌子的位置和朝向（牌子正面朝 facing）。 */
    record Pos(String world, int x, int y, int z, BlockFace facing) {
        Location loc() {
            World w = Bukkit.getWorld(world);
            return w == null ? null : new Location(w, x, y, z);
        }

        String key() {
            return world + "," + x + "," + y + "," + z;
        }

        @Override
        public String toString() {
            return world + "," + x + "," + y + "," + z + "," + facing.name();
        }

        static Pos parse(String s) {
            String[] p = s.split(",");
            if (p.length < 5) {
                return null;
            }
            try {
                return new Pos(p[0].trim(), Integer.parseInt(p[1].trim()), Integer.parseInt(p[2].trim()),
                        Integer.parseInt(p[3].trim()), BlockFace.valueOf(p[4].trim().toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException e) {
                return null;
            }
        }
    }

    private final BoardPlugin plugin;
    private final NamespacedKey labelKey;
    private final Map<Integer, Pos> positions = new HashMap<>();
    private final Map<String, Integer> byBlock = new HashMap<>();
    private final File file;

    Signs(BoardPlugin plugin) {
        this.plugin = plugin;
        this.labelKey = new NamespacedKey(plugin, "label");
        this.file = new File(plugin.getDataFolder(), "slots.yml");
    }

    void load() {
        positions.clear();
        byBlock.clear();
        if (!file.exists()) {
            plugin.getLogger().warning("没有 slots.yml：告示亭还没搭（先跑告示亭搭建脚本，或 /ggl admin bind 逐块绑定）");
            return;
        }
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        for (String k : y.getKeys(false)) {
            try {
                int no = Integer.parseInt(k.trim());
                Pos p = Pos.parse(y.getString(k, ""));
                if (no >= 1 && no <= 24 && p != null) {
                    positions.put(no, p);
                    byBlock.put(p.key(), no);
                }
            } catch (NumberFormatException ignored) {
                // 跳过写错的行
            }
        }
        plugin.getLogger().info("告示亭牌子位置 " + positions.size() + "/24");
    }

    void bind(int no, Block block, BlockFace facing) throws IOException {
        Pos old = positions.remove(no);
        if (old != null) {
            byBlock.remove(old.key());
            removeLabels(no);
        }
        Pos p = new Pos(block.getWorld().getName(), block.getX(), block.getY(), block.getZ(), facing);
        positions.put(no, p);
        byBlock.put(p.key(), no);
        YamlConfiguration y = file.exists() ? YamlConfiguration.loadConfiguration(file) : new YamlConfiguration();
        y.set(String.valueOf(no), p.toString());
        y.save(file);
    }

    Integer slotAt(Block b) {
        return byBlock.get(b.getWorld().getName() + "," + b.getX() + "," + b.getY() + "," + b.getZ());
    }

    Pos pos(int no) {
        return positions.get(no);
    }

    int count() {
        return positions.size();
    }

    // ---------- 文字 ----------

    String label(Slot s) {
        Settings c = plugin.settings();
        long now = System.currentTimeMillis();
        if (s.isEmpty()) {
            return null; // 空位不显示小字（旁边有「告示亭怎么用」悬浮字）
        }
        if (s.isGrace()) {
            return "已到期 · 保留到 " + plugin.date(s.graceUntil);
        }
        if (s.closed) {
            return s.ownerName + " · 打烊中";
        }
        if (s.warpBad != null) {
            return s.ownerName + " · 传送点失效";
        }
        long left = Math.max(0, s.expiresAt - now);
        long days = (left + c.dayMillis() - 1) / c.dayMillis();
        return s.ownerName + " · 剩 " + days + " 天 · 本期 " + s.visits + " 人来过";
    }

    String[] lines(Slot s) {
        Settings c = plugin.settings();
        String[] out = new String[4];
        if (s.isEmpty()) {
            out[0] = "【空位招租】";
            out[1] = fmt(c.price()) + " 金币 / " + c.days() + " 天";
            out[2] = "店门口输入";
            out[3] = "/ggl zu";
        } else if (!s.hasText()) {
            out[0] = s.ownerName + " 的店";
            out[1] = "正在装修…";
            out[2] = "";
            out[3] = "";
        } else {
            for (int i = 0; i < 4; i++) {
                out[i] = s.line(i);
            }
        }
        if (c.labelLine4()) {
            out[3] = label(s);
        }
        return out;
    }

    static String fmt(double v) {
        return v == Math.rint(v) ? String.valueOf((long) v) : String.format(Locale.ROOT, "%.2f", v);
    }

    // ---------- 画到世界上 ----------

    void renderAll() {
        for (int no : positions.keySet()) {
            render(no);
        }
    }

    /** 把第 no 块牌子按内存里的租约重画（牌子没了就补上）。区块没加载就跳过。 */
    void render(int no) {
        Pos p = positions.get(no);
        Slot s = plugin.slot(no);
        if (p == null || s == null) {
            return;
        }
        World w = Bukkit.getWorld(p.world);
        if (w == null || !w.isChunkLoaded(p.x >> 4, p.z >> 4)) {
            return;
        }
        Block b = w.getBlockAt(p.x, p.y, p.z);
        if (!(b.getState() instanceof Sign)) {
            Material m = plugin.settings().signMaterial();
            BlockData data = m.createBlockData();
            if (data instanceof Directional d) {
                d.setFacing(p.facing);
            }
            b.setBlockData(data, false);
        }
        BlockState st = b.getState();
        if (!(st instanceof Sign sign)) {
            return;
        }
        String[] text = lines(s);
        SignSide front = sign.getSide(Side.FRONT);
        for (int i = 0; i < 4; i++) {
            front.line(i, Component.text(text[i] == null ? "" : text[i]));
        }
        front.setColor(s.isEmpty() ? Slot.defaultColor : s.color);
        front.setGlowingText(s.isEmpty() ? Slot.defaultGlow : s.glow);
        SignSide back = sign.getSide(Side.BACK);
        for (int i = 0; i < 4; i++) {
            back.line(i, Component.empty());
        }
        sign.setWaxed(true);
        sign.update(true, false);
        renderLabel(no, p, s);
    }

    private void renderLabel(int no, Pos p, Slot s) {
        removeLabels(no);
        if (plugin.settings().labelLine4()) {
            return;
        }
        World w = Bukkit.getWorld(p.world);
        double[] off = plugin.settings().labelOffset();
        BlockFace f = p.facing;
        Location at = new Location(w, p.x + 0.5 + f.getModX() * 0.45 + off[0], p.y + 0.5 + off[1],
                p.z + 0.5 + f.getModZ() * 0.45 + off[2]);
        at.setYaw(yawOf(f));
        String text = label(s);
        if (text == null) {
            return;
        }
        NamedTextColor color = s.isEmpty() ? NamedTextColor.GRAY
                : (s.warpBad != null || s.closed || s.isGrace()) ? NamedTextColor.RED : NamedTextColor.YELLOW;
        float scale = plugin.settings().labelScale();
        w.spawn(at, TextDisplay.class, td -> {
            td.text(Component.text(text, color));
            td.setBillboard(Display.Billboard.FIXED);
            td.setBackgroundColor(org.bukkit.Color.fromARGB(0, 0, 0, 0));
            td.setShadowed(true);
            td.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(),
                    new Vector3f(scale, scale, scale), new AxisAngle4f()));
            td.setPersistent(false);
            td.getPersistentDataContainer().set(labelKey, PersistentDataType.INTEGER, no);
        });
    }

    private static float yawOf(BlockFace f) {
        return switch (f) {
            case NORTH -> 180f;
            case EAST -> -90f;
            case WEST -> 90f;
            default -> 0f;
        };
    }

    /** 删掉第 no 块牌子的小字（按 PDC 标记找，附近 3 格内）。 */
    void removeLabels(int no) {
        Pos p = positions.get(no);
        if (p == null) {
            return;
        }
        World w = Bukkit.getWorld(p.world);
        if (w == null || !w.isChunkLoaded(p.x >> 4, p.z >> 4)) {
            return;
        }
        for (Entity e : w.getNearbyEntities(new Location(w, p.x + 0.5, p.y + 0.5, p.z + 0.5), 3, 3, 3,
                en -> en instanceof TextDisplay)) {
            Integer tag = e.getPersistentDataContainer().get(labelKey, PersistentDataType.INTEGER);
            if (tag != null && tag == no) {
                e.remove();
            }
        }
    }

    /** 区块加载时：先清掉这个区块里遗留的小字，再重画这个区块里的牌子。 */
    void onChunkLoad(Chunk chunk) {
        for (Entity e : chunk.getEntities()) {
            if (e instanceof TextDisplay && e.getPersistentDataContainer().has(labelKey, PersistentDataType.INTEGER)) {
                e.remove();
            }
        }
        for (Map.Entry<Integer, Pos> en : positions.entrySet()) {
            Pos p = en.getValue();
            if (p.world.equals(chunk.getWorld().getName()) && (p.x >> 4) == chunk.getX() && (p.z >> 4) == chunk.getZ()) {
                render(en.getKey());
            }
        }
    }

    void removeAllLabels() {
        for (int no : positions.keySet()) {
            removeLabels(no);
        }
    }

    static String date(Instant i, java.time.ZoneId zone) {
        return DateTimeFormatter.ofPattern("MM-dd HH:mm").withZone(zone).format(i);
    }
}
