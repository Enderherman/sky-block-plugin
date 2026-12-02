package pw.mc1800.sg.guild;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import pw.mc1800.sg.common.db.Database;
import pw.mc1800.sg.common.util.Sync;
import pw.mc1800.sg.guild.model.Guild;
import pw.mc1800.sg.guild.model.Land;
import pw.mc1800.sg.guild.model.Member;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * 本区所有公会、成员、公会地的内存状态。开服时从数据库全量加载；之后以内存为准，
 * 每次改动异步写库（本区只有这一个服务端写这些表）。所有方法在主线程调用。
 */
public final class GuildManager {

    private final GuildPlugin plugin;
    private final GuildRepository repo;

    private final Map<Integer, Guild> guilds = new ConcurrentHashMap<>();
    private final Map<UUID, Member> members = new ConcurrentHashMap<>();
    private final Map<Integer, Land> landsByGuild = new ConcurrentHashMap<>();
    private final Map<Long, Land> landsByCell = new ConcurrentHashMap<>();
    /** 正在创建中的公会名（小写），防止两人同时创建同名公会。 */
    private final Set<String> creatingNames = new HashSet<>();
    /** 有金币操作正在写库的公会，期间拒绝该公会的其它金币操作，防止重复花钱。 */
    private final Set<Integer> busy = new HashSet<>();

    GuildManager(GuildPlugin plugin, GuildRepository repo) {
        this.plugin = plugin;
        this.repo = repo;
    }

    GuildRepository repo() {
        return repo;
    }

    Database db() {
        return plugin.database();
    }

    /** 开服时调用（阻塞），失败抛异常。 */
    void loadAll() {
        db().update(c -> {
            List<Guild> gs = repo.loadGuilds(c);
            List<Member> ms = repo.loadMembers(c);
            List<Land> ls = repo.loadLands(c);
            guilds.clear();
            members.clear();
            landsByGuild.clear();
            landsByCell.clear();
            for (Guild g : gs) {
                guilds.put(g.id(), g);
            }
            for (Member m : ms) {
                Guild g = guilds.get(m.guildId());
                if (g != null) {
                    members.put(m.uuid(), m);
                    g.members().put(m.uuid(), m);
                }
            }
            for (Land l : ls) {
                putLand(l);
            }
        }).join();
        plugin.getLogger().info("已加载 " + guilds.size() + " 个公会、" + members.size() + " 名成员、" + landsByGuild.size() + " 块公会地");
    }

    // ---------- 查询 ----------

    public Collection<Guild> guilds() {
        return guilds.values();
    }

    public Guild guild(int id) {
        return guilds.get(id);
    }

    public Member member(UUID uuid) {
        return members.get(uuid);
    }

    public Guild guildOf(UUID uuid) {
        Member m = members.get(uuid);
        return m == null ? null : guilds.get(m.guildId());
    }

    public Guild guildByName(String name) {
        for (Guild g : guilds.values()) {
            if (g.name().equalsIgnoreCase(name)) {
                return g;
            }
        }
        return null;
    }

    public boolean nameTaken(String name) {
        return guildByName(name) != null || creatingNames.contains(name.toLowerCase(Locale.ROOT));
    }

    public List<String> guildNames() {
        return guilds.values().stream().map(Guild::name).toList();
    }

    public Land land(int guildId) {
        return landsByGuild.get(guildId);
    }

    public Collection<Land> lands() {
        return landsByGuild.values();
    }

    public boolean cellUsed(int gx, int gz) {
        return landsByCell.containsKey(cellKey(gx, gz));
    }

    /** 位置所在的公会地（只看当前边长范围内）；不在公会世界或不在任何地里返回 null。 */
    public Land landAt(Location loc) {
        GuildSettings s = plugin.settings();
        if (loc.getWorld() == null || !loc.getWorld().getName().equals(s.worldName())) {
            return null;
        }
        int x = loc.getBlockX();
        int z = loc.getBlockZ();
        Land l = landsByCell.get(cellKey(s.grid().cellOf(x), s.grid().cellOf(z)));
        if (l == null || !s.grid().inside(l.gridX(), l.gridZ(), l.side(), x, z)) {
            return null;
        }
        return l;
    }

    // ---------- 修改内存 ----------

    void putGuild(Guild g) {
        guilds.put(g.id(), g);
    }

    void removeGuild(Guild g) {
        guilds.remove(g.id());
        for (UUID u : g.members().keySet()) {
            members.remove(u);
        }
    }

    void putMember(Guild g, Member m) {
        members.put(m.uuid(), m);
        g.members().put(m.uuid(), m);
    }

    void removeMember(Guild g, UUID uuid) {
        members.remove(uuid);
        g.members().remove(uuid);
    }

    void putLand(Land l) {
        landsByGuild.put(l.guildId(), l);
        landsByCell.put(cellKey(l.gridX(), l.gridZ()), l);
    }

    void removeLand(Land l) {
        landsByGuild.remove(l.guildId());
        landsByCell.remove(cellKey(l.gridX(), l.gridZ()));
    }

    boolean reserveName(String name) {
        return creatingNames.add(name.toLowerCase(Locale.ROOT));
    }

    void releaseName(String name) {
        creatingNames.remove(name.toLowerCase(Locale.ROOT));
    }

    boolean lock(int guildId) {
        return busy.add(guildId);
    }

    void unlock(int guildId) {
        busy.remove(guildId);
    }

    // ---------- 写库工具 ----------

    /** 异步写库，失败只记日志。 */
    void write(String what, Database.SqlConsumer fn) {
        db().update(fn).exceptionally(t -> {
            db().logError(what, t);
            return null;
        });
    }

    /** 异步执行，成功后在主线程回调 onOk，失败在主线程回调 onFail。 */
    <T> void call(String what, Database.SqlFunction<T> fn, Consumer<T> onOk, Consumer<Throwable> onFail) {
        CompletableFuture<T> f = db().transaction(fn);
        f.whenCompleteAsync((v, t) -> {
            if (t == null) {
                onOk.accept(v);
            } else {
                db().logError(what, t);
                onFail.accept(t);
            }
        }, Sync.main(plugin));
    }

    void log(int guildId, UUID actor, String type, Double amount, String detail) {
        write("公会日志", c -> repo.log(c, guildId, actor, type, amount, detail));
    }

    void saveGuild(Guild g) {
        write("保存公会 " + g.name(), c -> repo.updateGuild(c, g));
    }

    void saveMember(Member m) {
        write("保存成员 " + m.name(), c -> repo.upsertMember(c, m));
    }

    void saveLand(Land l) {
        write("保存公会地 " + l.guildId(), c -> repo.upsertLand(c, l));
    }

    /** 公会在线成员。 */
    public List<Player> onlineMembers(Guild g) {
        return g.members().keySet().stream().map(Bukkit::getPlayer).filter(p -> p != null && p.isOnline()).toList();
    }

    static long cellKey(int gx, int gz) {
        return ((long) gx << 32) ^ (gz & 0xffffffffL);
    }
}
