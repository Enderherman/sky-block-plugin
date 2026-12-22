package pw.mc1800.sg.abyss;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

import java.util.Random;

/** 首领技能。所有大招都先在地上画红圈 / 红线，过一会儿才打下来，走开就没事。 */
final class BossFight {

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
            default -> {
                if (turn % 2 == 1) {
                    run.hint("&b冰锥要落下来了，离开圈子！");
                    for (int i = 0; i < 7; i++) {
                        circle(i == 0 ? run.player.getLocation() : near(run.player.getLocation(), 7), 2.5, 30, 1.3, 0);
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
            default -> Kind.BINGSHI;
        };
        run.hint("&c" + foe.kind.title + " 叫来了帮手！");
        world.playSound(foe.mob.getLocation(), Sound.ENTITY_EVOKER_PREPARE_SUMMON, 1f, 0.8f);
        for (int i = 0; i < 3; i++) {
            run.spawn(k, Arena.randomSpot(world, run.slot, run.room(), run.player.getLocation(), 5, rnd));
        }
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
            if (flat(run.player.getLocation(), c) <= r && run.player.getLocation().getY() < c.getY() + 3) {
                hit(power);
                if (lift > 0) {
                    run.player.setVelocity(run.player.getVelocity().setY(lift));
                }
            }
        });
    }

    /** 跟着玩家脚下连续落 n 个圈。 */
    private void chase(int n, int gap, double r, double power) {
        for (int i = 0; i < n; i++) {
            later(i * gap, () -> circle(run.player.getLocation(), r, 20, power, 0.4));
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
            Vector d = run.player.getLocation().toVector().subtract(c.toVector()).setY(0);
            for (int i = 0; i < 2; i++) {
                double a = off + i * Math.PI / 2;
                if (Math.abs(d.getX() * Math.sin(a) - d.getZ() * Math.cos(a)) <= 1.3) {
                    hit(1.5);
                    run.player.setFireTicks(60);
                    break;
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
        Location to = ground(run.player.getLocation());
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
            Vector d = run.player.getLocation().toVector().subtract(from.toVector()).setY(0);
            double along = d.dot(v);
            if (along >= -1 && along <= 15 && d.clone().subtract(v.clone().multiply(along)).length() <= 1.6) {
                hit(1.6);
                run.player.setVelocity(v.clone().multiply(1.1).setY(0.4));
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
            if (flat(run.player.getLocation(), c) > 6) {
                hit(1.6);
                run.player.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 60, 1));
            }
        });
    }

    private void hit(double power) {
        run.skillDamage = foe.damage * power;
        try {
            run.player.setNoDamageTicks(0);
            run.player.damage(run.skillDamage, foe.mob);
        } finally {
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
