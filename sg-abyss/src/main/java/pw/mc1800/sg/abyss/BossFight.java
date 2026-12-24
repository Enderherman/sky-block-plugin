package pw.mc1800.sg.abyss;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

import java.util.List;
import java.util.Random;

/** 首领技能。所有大招都先在地上画红圈 / 红线，过一会儿才打下来，走开就没事。 */
final class BossFight {

    /** 技能打中的那一刻挂在首领身上，SG-RPG 的玄铁重盾靠它认出首领重击。 */
    private static final String HEAVY_TAG = "sg_heavy";

    private final AbyssPlugin plugin;
    private final Run run;
    private final Run.Foe foe;
    private final int floor;
    private final World world;
    private final Random rnd = new Random();
    private int ticks;
    private int nextSkill = 60;
    private int turn;
    private int summons;

    BossFight(AbyssPlugin plugin, Run run, Run.Foe foe) {
        this.plugin = plugin;
        this.run = run;
        this.foe = foe;
        this.floor = run.floor();
        this.world = run.world;
    }

    Run.Foe foe() {
        return foe;
    }

    private double hpPart() {
        return foe.mob.getHealth() / foe.mob.getAttribute(Attribute.MAX_HEALTH).getValue();
    }

    /** 每 5 tick 一次。 */
    void tick() {
        ticks += 5;
        double hp = hpPart();
        if ((summons == 0 && hp < 0.7) || (summons == 1 && hp < 0.35)) {
            summons++;
            summon();
        }
        if (ticks < nextSkill) {
            return;
        }
        // 半血以下出招更快
        nextSkill = ticks + (hp < 0.5 ? 70 : 100);
        turn++;
        switch (foe.kind) {
            case BOSS_JUEMU -> {
                if (turn % 2 == 1) {
                    run.hint("&c掘墓领主举起了铁铲，离开红圈！");
                    circle(foe.mob.getLocation(), 5, 30, 1.6, 0.9);
                } else {
                    run.hint("&c脚下的坟土在动！");
                    chase(4, 12, 2.2, 1.2);
                }
            }
            case BOSS_RONGLU -> {
                if (turn % 2 == 1) {
                    run.hint("&6地面裂开了，离开火线！");
                    cross(turn % 4 == 1);
                } else {
                    run.hint("&6熔炉之心朝你冲过来了！");
                    charge();
                }
            }
            case BOSS_SHOUWANG -> {
                if (turn % 2 == 1) {
                    run.hint("&3守望者在蓄力，离开这条线！");
                    sonic();
                } else {
                    run.hint("&3声波一圈圈荡开，站到圈和圈中间！");
                    ripples();
                }
            }
            case BOSS_NIHAI -> {
                if (turn % 2 == 1) {
                    run.hint("&9半边大厅要被淹了，跑到另一边！");
                    tide();
                } else {
                    run.hint("&9漩涡把你往里拉，快往外跑！");
                    whirl();
                }
            }
            case BOSS_LIEXI -> {
                if (turn % 2 == 1) {
                    run.hint("&5裂隙君主消失了，小心背后！");
                    blink();
                } else {
                    run.hint("&5地板在碎裂，站到没亮的格子上！");
                    tiles();
                }
            }
            default -> {
                if (turn % 2 == 1) {
                    run.hint("&b冰锥要落下来了，离开圈子！");
                    for (Member m : run.alive()) {
                        for (int i = 0; i < 7; i++) {
                            circle(i == 0 ? m.player.getLocation() : near(m.player.getLocation(), 7), 2.5, 30, 1.3, 0);
                        }
                    }
                } else {
                    run.hint("&b寒气正在聚拢，快跑到霜语者身边！");
                    ringOutside();
                }
            }
        }
    }

    private Location near(Location c, int r) {
        Location l = c.clone().add(rnd.nextInt(-r, r + 1), 0, rnd.nextInt(-r, r + 1));
        l.setY(Arena.center(world, run.slot, run.room()).getY());
        return l;
    }

    private void summon() {
        Kind k = switch (foe.kind) {
            case BOSS_JUEMU -> Kind.GONGSHOU;
            case BOSS_RONGLU -> Kind.JIAOSHI;
            case BOSS_SHOUWANG -> Kind.YOUCHONG;
            case BOSS_NIHAI -> Kind.NISHUI;
            case BOSS_LIEXI -> Kind.MOYING;
            default -> Kind.BINGSHI;
        };
        run.hint("&c" + foe.kind.title + " 叫来了帮手！");
        world.playSound(foe.mob.getLocation(), Sound.ENTITY_EVOKER_PREPARE_SUMMON, 1f, 0.8f);
        for (int i = 0; i < 2 + run.alive().size(); i++) {
            run.spawn(k, Arena.randomSpot(world, run.slot, run.room(), someone().getLocation(), 5, rnd));
        }
    }

    /** 随机一个还站着的人。 */
    private Player someone() {
        List<Member> l = run.alive();
        return (l.isEmpty() ? run.members().getFirst() : l.get(rnd.nextInt(l.size()))).player;
    }

    /** 雷霆词缀：往一个人脚下放一个圈。 */
    void strike() {
        circle(someone().getLocation(), 2.5, 25, 0.8, 0);
    }

    // ---------- 预警 + 落地 ----------

    private Location ground(Location l) {
        Location g = l.clone();
        g.setY(Arena.center(world, run.slot, run.room()).getY() + 0.1);
        return g;
    }

    private void later(int delay, Runnable r) {
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (run.live(floor) && foe.mob.isValid() && !foe.mob.isDead()) {
                r.run();
            }
        }, delay);
    }

    /** 红圈 delay tick 后爆开。power：首领普攻的倍数。 */
    private void circle(Location at, double r, int delay, double power, double lift) {
        Location c = ground(at);
        for (int t = 0; t < delay; t += 5) {
            later(t, () -> ring(c, r, 0xff2020));
        }
        later(delay, () -> {
            world.spawnParticle(Particle.EXPLOSION, c, 4, r / 2, 0.2, r / 2, 0);
            world.playSound(c, Sound.ENTITY_GENERIC_EXPLODE, 0.7f, 0.9f);
            for (Member m : run.alive()) {
                Player p = m.player;
                if (flat(p.getLocation(), c) <= r && p.getLocation().getY() < c.getY() + 3) {
                    hit(m, power);
                    if (lift > 0) {
                        p.setVelocity(p.getVelocity().setY(lift));
                    }
                }
            }
        });
    }

    /** 跟着玩家脚下连续落 n 个圈。 */
    private void chase(int n, int gap, double r, double power) {
        for (int i = 0; i < n; i++) {
            later(i * gap, () -> run.alive().forEach(m -> circle(m.player.getLocation(), r, 20, power, 0.4)));
        }
    }

    private void cross(boolean diagonal) {
        Location c = ground(foe.mob.getLocation());
        double off = diagonal ? Math.PI / 4 : 0;
        for (int t = 0; t < 30; t += 5) {
            later(t, () -> beams(c, off, Particle.SMALL_FLAME));
        }
        later(30, () -> {
            beams(c, off, Particle.LAVA);
            beams(c, off, Particle.FLAME);
            world.playSound(c, Sound.ITEM_FIRECHARGE_USE, 1f, 0.7f);
            for (Member m : run.alive()) {
                Vector d = m.player.getLocation().toVector().subtract(c.toVector()).setY(0);
                for (int i = 0; i < 2; i++) {
                    double a = off + i * Math.PI / 2;
                    if (Math.abs(d.getX() * Math.sin(a) - d.getZ() * Math.cos(a)) <= 1.3) {
                        hit(m, 1.5);
                        m.player.setFireTicks(60);
                        break;
                    }
                }
            }
        });
    }

    private void beams(Location c, double off, Particle p) {
        for (int i = 0; i < 4; i++) {
            double a = off + i * Math.PI / 2;
            line(world, c, c.clone().add(Math.cos(a) * 20, 0, Math.sin(a) * 20), p);
        }
    }

    private void charge() {
        Location from = ground(foe.mob.getLocation());
        Location to = ground(someone().getLocation());
        Vector dir = to.toVector().subtract(from.toVector());
        if (dir.lengthSquared() < 1) {
            dir = new Vector(0, 0, 1);
        }
        Vector v = dir.normalize();
        Location end = from.clone().add(v.clone().multiply(14));
        for (int t = 0; t < 25; t += 5) {
            later(t, () -> {
                for (double d = 0; d <= 14; d += 0.4) {
                    world.spawnParticle(Particle.DUST, from.clone().add(v.clone().multiply(d)), 1, 0.5, 0, 0.5, 0, Run.dust(0xff2020));
                }
            });
        }
        later(25, () -> {
            foe.mob.setVelocity(v.clone().multiply(2.2).setY(0.25));
            line(world, from, end, Particle.FLAME);
            world.playSound(from, Sound.ENTITY_RAVAGER_ROAR, 0.8f, 1.2f);
            for (Member m : run.alive()) {
                if (onLine(m, from, v, 15, 1.6)) {
                    hit(m, 1.6);
                    m.player.setVelocity(v.clone().multiply(1.1).setY(0.4));
                }
            }
        });
    }

    /** 反过来：离首领 6 格以外的都会冻伤。 */
    private void ringOutside() {
        Location c = ground(foe.mob.getLocation());
        for (int t = 0; t < 45; t += 5) {
            later(t, () -> {
                ring(c, 6, 0x40ff60);
                world.spawnParticle(Particle.SNOWFLAKE, c, 60, 9, 0.5, 9, 0.01);
            });
        }
        later(45, () -> {
            world.playSound(c, Sound.BLOCK_GLASS_BREAK, 1f, 0.6f);
            world.spawnParticle(Particle.SNOWFLAKE, c, 300, 9, 1, 9, 0.1);
            for (Member m : run.alive()) {
                if (flat(m.player.getLocation(), c) > 6) {
                    hit(m, 1.6);
                    m.player.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 60, 1));
                }
            }
        });
    }

    private static boolean onLine(Member m, Location from, Vector v, double len, double half) {
        Vector d = m.player.getLocation().toVector().subtract(from.toVector()).setY(0);
        double along = d.dot(v);
        return along >= -1 && along <= len && d.clone().subtract(v.clone().multiply(along)).length() <= half;
    }

    /** 声波：朝一个人画一条长线，打穿整个大厅。 */
    private void sonic() {
        Location from = ground(foe.mob.getLocation());
        Vector dir = ground(someone().getLocation()).toVector().subtract(from.toVector());
        Vector v = dir.lengthSquared() < 1 ? new Vector(0, 0, 1) : dir.normalize();
        Location end = from.clone().add(v.clone().multiply(30));
        for (int t = 0; t < 30; t += 5) {
            later(t, () -> line(world, from, end, Particle.SCULK_SOUL));
        }
        later(30, () -> {
            for (double d = 0; d <= 30; d += 2) {
                world.spawnParticle(Particle.SONIC_BOOM, from.clone().add(v.clone().multiply(d)).add(0, 1, 0), 1, 0, 0, 0, 0);
            }
            world.playSound(from, Sound.ENTITY_WARDEN_SONIC_BOOM, 1f, 1f);
            for (Member m : run.alive()) {
                if (onLine(m, from, v, 30, 1.8)) {
                    hit(m, 1.8);
                    m.player.setVelocity(v.clone().multiply(0.9).setY(0.35));
                }
            }
        });
    }

    /** 三圈声波依次炸开：先提示的先炸。 */
    private void ripples() {
        Location c = ground(foe.mob.getLocation());
        double[][] bands = {{0, 4}, {6, 9}, {11, 14}};
        for (int i = 0; i < bands.length; i++) {
            double in = bands[i][0];
            double out = bands[i][1];
            int at = 30 + i * 12;
            for (int t = 0; t < at; t += 6) {
                later(t, () -> {
                    if (in > 0) {
                        ring(c, in, 0xff2020);
                    }
                    ring(c, out, 0xff2020);
                });
            }
            later(at, () -> {
                world.playSound(c, Sound.BLOCK_SCULK_SHRIEKER_SHRIEK, 0.6f, 1.3f);
                for (double r = in + 1; r < out; r += 1) {
                    ring(c, r, 0x20d0d0);
                }
                for (Member m : run.alive()) {
                    double d = flat(m.player.getLocation(), c);
                    if (d >= in && d <= out) {
                        hit(m, 1.2);
                    }
                }
            });
        }
    }

    /** 潮水：以大厅正中为界，淹掉一半。 */
    private void tide() {
        Location c = Arena.center(world, run.slot, run.room());
        boolean alongX = rnd.nextBoolean();
        int side = rnd.nextBoolean() ? 1 : -1;
        for (int t = 0; t < 40; t += 5) {
            later(t, () -> {
                for (int a = -16; a <= 16; a += 2) {
                    for (int b = 1; b <= 16; b += 3) {
                        world.spawnParticle(Particle.DUST, c.getX() + (alongX ? b * side : a), c.getY() + 0.1,
                                c.getZ() + (alongX ? a : b * side), 1, 0.4, 0, 0.4, 0, Run.dust(0x3060ff));
                    }
                }
            });
        }
        later(40, () -> {
            world.playSound(c, Sound.ENTITY_PLAYER_SPLASH_HIGH_SPEED, 1f, 0.6f);
            world.spawnParticle(Particle.SPLASH, c.clone().add(alongX ? 8 * side : 0, 0.5, alongX ? 0 : 8 * side), 400,
                    alongX ? 4 : 8, 0.5, alongX ? 8 : 4, 0.2);
            for (Member m : run.alive()) {
                Location l = m.player.getLocation();
                if ((alongX ? l.getX() - c.getX() : l.getZ() - c.getZ()) * side > 0) {
                    hit(m, 1.7);
                }
            }
        });
    }

    /** 漩涡：一直把人往首领身边拉，最后炸开。 */
    private void whirl() {
        Location c = ground(foe.mob.getLocation());
        for (int t = 0; t < 50; t += 5) {
            later(t, () -> {
                ring(c, 6, 0xff2020);
                world.spawnParticle(Particle.BUBBLE_POP, c, 40, 4, 0.3, 4, 0.05);
                for (Member m : run.alive()) {
                    Vector d = c.toVector().subtract(m.player.getLocation().toVector()).setY(0);
                    if (d.lengthSquared() > 1 && d.lengthSquared() < 144) {
                        m.player.setVelocity(m.player.getVelocity().add(d.normalize().multiply(0.13)));
                    }
                }
            });
        }
        later(50, () -> {
            world.spawnParticle(Particle.SPLASH, c, 300, 3, 0.6, 3, 0.3);
            world.playSound(c, Sound.ENTITY_GENERIC_EXPLODE, 0.7f, 0.7f);
            for (Member m : run.alive()) {
                if (flat(m.player.getLocation(), c) <= 6) {
                    hit(m, 1.6);
                    m.player.setVelocity(new Vector(0, 0.8, 0));
                }
            }
        });
    }

    /** 闪到一个人背后，劈一圈。 */
    private void blink() {
        Player p = someone();
        world.spawnParticle(Particle.PORTAL, foe.mob.getLocation().add(0, 1, 0), 60, 0.4, 0.8, 0.4, 0.5);
        later(15, () -> {
            Location to = p.getLocation();
            to = to.subtract(to.getDirection().setY(0).multiply(2));
            to.setY(Arena.center(world, run.slot, run.room()).getY());
            if (run.contains(to) && to.getBlock().isPassable() && to.clone().add(0, 1, 0).getBlock().isPassable()) {
                foe.mob.teleport(to);
            }
            world.playSound(foe.mob.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 1f, 0.7f);
            circle(foe.mob.getLocation(), 4, 20, 1.6, 0.4);
        });
    }

    /** 棋盘格：亮的格子会炸。 */
    private void tiles() {
        Location c = Arena.center(world, run.slot, run.room());
        int odd = rnd.nextInt(2);
        int size = 5;
        for (int t = 0; t < 35; t += 5) {
            later(t, () -> {
                for (int x = -17; x <= 17; x++) {
                    for (int z = -17; z <= 17; z++) {
                        if ((x + z) % 2 == 0 && lit(x, z, size, odd)) {
                            world.spawnParticle(Particle.DUST, c.getX() + x, c.getY() + 0.1, c.getZ() + z, 1, 0.1, 0, 0.1, 0, Run.dust(0xc040ff));
                        }
                    }
                }
            });
        }
        later(35, () -> {
            world.playSound(c, Sound.BLOCK_END_PORTAL_SPAWN, 0.4f, 1.6f);
            world.spawnParticle(Particle.REVERSE_PORTAL, c, 400, 9, 0.5, 9, 0.1);
            for (Member m : run.alive()) {
                Location l = m.player.getLocation();
                if (lit((int) Math.round(l.getX() - c.getX()), (int) Math.round(l.getZ() - c.getZ()), size, odd)) {
                    hit(m, 1.6);
                }
            }
        });
    }

    private static boolean lit(int x, int z, int size, int odd) {
        return Math.floorMod(Math.floorDiv(x + 2, size) + Math.floorDiv(z + 2, size), 2) == odd;
    }

    private void hit(Member m, double power) {
        run.skillDamage = foe.damage * power * (m.has(Relic.TIDENG) ? 0.7 : 1);
        foe.mob.addScoreboardTag(HEAVY_TAG);
        try {
            m.player.setNoDamageTicks(0);
            m.player.damage(run.skillDamage, foe.mob);
        } finally {
            foe.mob.removeScoreboardTag(HEAVY_TAG);
            run.skillDamage = 0;
        }
    }

    private static double flat(Location a, Location b) {
        return Math.hypot(a.getX() - b.getX(), a.getZ() - b.getZ());
    }

    private void ring(Location c, double r, int rgb) {
        int n = (int) (r * 10);
        for (int i = 0; i < n; i++) {
            double a = Math.PI * 2 * i / n;
            world.spawnParticle(Particle.DUST, c.getX() + Math.cos(a) * r, c.getY(), c.getZ() + Math.sin(a) * r,
                    1, 0, 0, 0, 0, Run.dust(rgb));
        }
    }

    static void line(World w, Location a, Location b, Particle p) {
        Vector d = b.toVector().subtract(a.toVector());
        double len = d.length();
        if (len < 0.1) {
            return;
        }
        d.normalize();
        for (double x = 0; x <= len; x += 0.5) {
            w.spawnParticle(p, a.clone().add(d.clone().multiply(x)), 1, 0.05, 0.02, 0.05, 0);
        }
    }
}
