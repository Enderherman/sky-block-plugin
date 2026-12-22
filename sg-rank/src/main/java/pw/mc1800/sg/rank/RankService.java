package pw.mc1800.sg.rank;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import pw.mc1800.sg.common.lang.Messages;
import pw.mc1800.sg.common.util.Sync;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.UnaryOperator;

/** 军衔核心逻辑：缓存在线玩家数据、处理击杀、改经验、晋升。 */
public final class RankService {

    /** 一次击杀写库后的结果。 */
    record KillResult(RankData killerBefore, RankData killerAfter, RankData victimBefore, RankData victimAfter,
                      int gain, String reason) {
    }

    private final RankPlugin plugin;
    private final RankRepository repo;
    private final Map<UUID, RankData> online = new ConcurrentHashMap<>();
    private final Map<Integer, CachedTop> topCache = new ConcurrentHashMap<>();

    private record CachedTop(long at, List<RankRepository.TopEntry> entries) {
    }

    RankService(RankPlugin plugin, RankRepository repo) {
        this.plugin = plugin;
        this.repo = repo;
    }

    private RankSettings settings() {
        return plugin.settings();
    }

    /** 在线玩家的缓存数据；没加载完时为 null。 */
    public RankData cached(UUID uuid) {
        return online.get(uuid);
    }

    public RankLevel levelOf(RankData d) {
        return settings().rules().levelFor(d.exp());
    }

    // ---------- 进服 / 退服 ----------

    void loadPlayer(Player player) {
        UUID uuid = player.getUniqueId();
        String name = player.getName();
        repo.db().query(c -> {
            repo.ensure(c, uuid, name);
            return repo.load(c, uuid, false);
        }).thenAcceptAsync(data -> {
            if (data == null || !player.isOnline()) {
                return;
            }
            // 配置改过门槛时，按经验重新算等级
            int lv = levelOf(data).id();
            if (lv != data.level()) {
                RankData fixed = data.withExp(data.exp(), lv);
                repo.db().update(c -> repo.save(c, fixed));
                data = fixed;
            }
            online.put(uuid, data);
            syncPrefix(uuid, lv);
            plugin.rankChanged(uuid);
        }, Sync.main(plugin)).exceptionally(t -> {
            repo.db().logError("加载军衔 " + name, t);
            return null;
        });
    }

    void unloadPlayer(UUID uuid) {
        online.remove(uuid);
    }

    // ---------- 击杀 ----------

    /**
     * 防刷检查已经在监听器里做完；blockedReason 不为 null 时击杀方不加经验，只记日志。
     */
    void handleKill(Player killer, Player victim, String blockedReason) {
        RankData killerCache = online.get(killer.getUniqueId());
        RankData victimCache = online.get(victim.getUniqueId());
        RankSettings s = settings();
        String world = victim.getWorld().getName();
        UUID k = killer.getUniqueId();
        UUID v = victim.getUniqueId();
        String kName = killer.getName();
        String vName = victim.getName();
        LocalDate today = LocalDate.now();

        repo.db().transaction(c -> {
            repo.ensure(c, k, kName);
            repo.ensure(c, v, vName);
            // 固定加锁顺序，避免两人同时互杀时死锁
            RankData a;
            RankData b;
            if (k.toString().compareTo(v.toString()) < 0) {
                a = repo.load(c, k, true);
                b = repo.load(c, v, true);
            } else {
                b = repo.load(c, v, true);
                a = repo.load(c, k, true);
            }
            RankRules rules = s.rules();
            int gain = 0;
            String reason = blockedReason;
            RankData killerAfter;
            if (reason == null) {
                RankRules.Gain g = rules.gain(a.dailyExp(), a.dailyDate(), today,
                        rules.levelFor(a.exp()).id(), rules.levelFor(b.exp()).id());
                gain = g.exp();
                reason = g.reason();
                int exp = a.exp() + gain;
                killerAfter = a.withKill(exp, rules.levelFor(exp).id(), g.dailyExp(), g.dailyDate());
            } else {
                killerAfter = a.withKill(a.exp(), a.level(), a.dailyExp(), a.dailyDate());
            }
            int vExp = rules.expAfterDeath(b.exp());
            RankData victimAfter = b.withDeath(vExp, rules.levelFor(vExp).id());
            repo.save(c, killerAfter);
            repo.save(c, victimAfter);
            repo.logKill(c, s.serverId(), k, v, gain, reason, world);
            return new KillResult(a, killerAfter, b, victimAfter, gain, reason);
        }).thenAcceptAsync(r -> {
            applyLocal(r.killerBefore(), r.killerAfter());
            applyLocal(r.victimBefore(), r.victimAfter());
            Messages msg = plugin.messages();
            if (r.gain() > 0) {
                msg.send(killer, "kill.gain", Messages.text("victim", vName), Messages.text("exp", r.gain()),
                        Messages.text("total", r.killerAfter().exp()));
            } else if (r.reason() != null) {
                msg.send(killer, "kill.blocked." + r.reason(), Messages.text("victim", vName));
            }
            int lost = r.victimBefore().exp() - r.victimAfter().exp();
            if (lost > 0 && victim.isOnline()) {
                msg.send(victim, "kill.lost", Messages.text("killer", kName), Messages.text("exp", lost));
            }
        }, Sync.main(plugin)).exceptionally(t -> {
            repo.db().logError("处理击杀 " + kName + " -> " + vName, t);
            if (killerCache != null || victimCache != null) {
                plugin.messages().send(killer, "db-busy");
            }
            return null;
        });
    }

    // ---------- 管理员改经验 ----------

    /** 按名字找玩家（先找在线的，再查库），然后修改经验。结果回主线程。 */
    CompletableFuture<RankData> modifyExp(String name, UnaryOperator<Integer> change) {
        Player p = Bukkit.getPlayerExact(name);
        UUID onlineUuid = p == null ? null : p.getUniqueId();
        return repo.db().transaction(c -> {
            RankData before;
            if (onlineUuid != null) {
                repo.ensure(c, onlineUuid, name);
                before = repo.load(c, onlineUuid, true);
            } else {
                RankData found = repo.findByName(c, name);
                before = found == null ? null : repo.load(c, found.uuid(), true);
            }
            if (before == null) {
                return null;
            }
            int exp = Math.max(0, change.apply(before.exp()));
            RankData after = before.withExp(exp, settings().rules().levelFor(exp).id());
            repo.save(c, after);
            return new RankData[]{before, after};
        }).thenApplyAsync(pair -> {
            if (pair == null) {
                return null;
            }
            applyLocal(pair[0], pair[1]);
            return pair[1];
        }, Sync.main(plugin));
    }

    /** 查任意玩家（在线用缓存，不在线查库）。 */
    CompletableFuture<RankData> lookup(String name) {
        Player p = Bukkit.getPlayerExact(name);
        if (p != null && online.containsKey(p.getUniqueId())) {
            return CompletableFuture.completedFuture(online.get(p.getUniqueId()));
        }
        return repo.db().query(c -> repo.findByName(c, name));
    }

    CompletableFuture<List<RankRepository.TopEntry>> top(int page) {
        RankSettings s = settings();
        CachedTop cached = topCache.get(page);
        if (cached != null && System.currentTimeMillis() - cached.at() < s.topCacheMillis()) {
            return CompletableFuture.completedFuture(cached.entries());
        }
        int size = s.topPageSize();
        return repo.db().query(c -> repo.top(c, (page - 1) * size, size)).thenApply(list -> {
            topCache.put(page, new CachedTop(System.currentTimeMillis(), list));
            return list;
        });
    }

    void clearTopCache() {
        topCache.clear();
        boardAt = 0;
    }

    // ---------- 排行榜变量（悬浮字用） ----------

    private volatile List<RankRepository.TopEntry> board = List.of();
    private volatile long boardAt;
    private final AtomicBoolean boardLoading = new AtomicBoolean();

    /** 前 10 名快照，供 PlaceholderAPI 在主线程直接读；过期时后台刷新一次，不阻塞。 */
    List<RankRepository.TopEntry> board() {
        if (System.currentTimeMillis() - boardAt > settings().topCacheMillis() && boardLoading.compareAndSet(false, true)) {
            repo.db().query(c -> repo.top(c, 0, 10)).whenComplete((list, err) -> {
                if (list != null) {
                    board = List.copyOf(list);
                }
                boardAt = System.currentTimeMillis();
                boardLoading.set(false);
            });
        }
        return board;
    }

    // ---------- 晋升 / 前缀 ----------

    /** 主线程：更新缓存；等级变化时换前缀，升级时广播并执行奖励命令。 */
    private void applyLocal(RankData before, RankData after) {
        if (online.containsKey(after.uuid())) {
            online.put(after.uuid(), after);
            plugin.rankChanged(after.uuid());
        }
        if (before.level() == after.level()) {
            return;
        }
        syncPrefix(after.uuid(), after.level());
        if (after.level() > before.level()) {
            promote(after, before.level());
        }
    }

    private void promote(RankData d, int oldLevel) {
        RankRules rules = settings().rules();
        RankLevel lv = rules.byId(d.level());
        Component msg = plugin.messages().get("promote.broadcast",
                Messages.text("player", d.name()),
                Messages.text("rank", lv.name()),
                Messages.parsed("rank_prefix", lv.prefix()));
        plugin.broadcaster().broadcast(msg);
        for (RankLevel l : rules.levels()) {
            if (l.id() > oldLevel && l.id() <= d.level()) {
                for (String cmd : settings().promoteCommands()) {
                    String line = cmd.replace("{player}", d.name())
                            .replace("{rank}", l.name())
                            .replace("{rank_id}", String.valueOf(l.id()));
                    Bukkit.dispatchCommand(Bukkit.getConsoleSender(), line);
                }
            }
        }
    }

    /** 把 LuckPerms 前缀设成该等级的前缀。 */
    void syncPrefix(UUID uuid, int levelId) {
        RankSettings s = settings();
        String mini = s.rules().byId(levelId).prefix();
        String value = "minimessage".equalsIgnoreCase(s.luckPermsPrefixFormat()) ? mini
                : LegacyComponentSerializer.legacyAmpersand().serialize(plugin.messages().miniMessage().deserialize(mini));
        plugin.prefixHook().setPrefix(uuid, s.prefixWeight(), value);
    }

    /** 重载配置后，在线玩家按新门槛重新算等级。 */
    void recomputeOnline() {
        for (RankData d : List.copyOf(online.values())) {
            int lv = levelOf(d).id();
            if (lv != d.level()) {
                RankData fixed = d.withExp(d.exp(), lv);
                online.put(d.uuid(), fixed);
                repo.db().update(c -> repo.save(c, fixed));
            }
            syncPrefix(d.uuid(), lv);
            plugin.rankChanged(d.uuid());
        }
    }
}
