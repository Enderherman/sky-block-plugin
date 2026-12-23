package pw.mc1800.sg.rpg;

import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.UUID;

/**
 * 通过反射调用 SG-Shop 的回收（Recycler），保证旋风棒卖箱子和 /hs 用同一套价格、手续费、记录与异常停收。
 * SG-Shop 不在或版本对不上时 available() 为 false。
 */
final class ShopBridge {

    record Quote(double value, int items) {
    }

    record Result(List<ItemStack> rejected, int payout, double fee, String error) {
    }

    private final Plugin shop;
    private Method recyclerM, catalogM, matchM, sellM, loadedM, dynamicM, globalM, feeM, settingsM;
    private Method mGroup, mCount, mMult, pricePerItemM;
    private Method sRejected, sPayout, sFee, sError;
    private Field freeWorldsF;
    private final boolean ok;

    ShopBridge(Plugin shop, java.util.logging.Logger log) {
        this.shop = shop;
        boolean good = false;
        if (shop != null) {
            try {
                ClassLoader cl = shop.getClass().getClassLoader();
                Class<?> plugin = shop.getClass();
                Class<?> rec = Class.forName("pw.mc1800.sg.shop.Recycler", false, cl);
                Class<?> cat = Class.forName("pw.mc1800.sg.shop.Catalog", false, cl);
                Class<?> grp = Class.forName("pw.mc1800.sg.shop.Catalog$Group", false, cl);
                Class<?> match = Class.forName("pw.mc1800.sg.shop.Catalog$Match", false, cl);
                Class<?> sale = Class.forName("pw.mc1800.sg.shop.Recycler$Sale", false, cl);
                Class<?> settings = Class.forName("pw.mc1800.sg.shop.Settings", false, cl);
                recyclerM = acc(plugin.getDeclaredMethod("recycler"));
                settingsM = acc(plugin.getDeclaredMethod("settings"));
                freeWorldsF = settings.getDeclaredField("freeWorlds");
                freeWorldsF.setAccessible(true);
                catalogM = acc(rec.getDeclaredMethod("catalog"));
                sellM = acc(rec.getDeclaredMethod("sell", Player.class, List.class, boolean.class));
                loadedM = acc(rec.getDeclaredMethod("loaded", UUID.class));
                dynamicM = acc(rec.getDeclaredMethod("dynamicOf", grp));
                globalM = acc(rec.getDeclaredMethod("globalFactor"));
                feeM = acc(feeMethod(rec));
                matchM = acc(cat.getDeclaredMethod("match", ItemStack.class));
                mGroup = acc(match.getDeclaredMethod("group"));
                mCount = acc(match.getDeclaredMethod("count"));
                mMult = acc(match.getDeclaredMethod("priceMult"));
                pricePerItemM = acc(grp.getDeclaredMethod("pricePerItem"));
                sRejected = acc(sale.getDeclaredMethod("rejected"));
                sPayout = acc(sale.getDeclaredMethod("payout"));
                sFee = acc(sale.getDeclaredMethod("fee"));
                sError = acc(sale.getDeclaredMethod("error"));
                good = true;
            } catch (ReflectiveOperationException | RuntimeException e) {
                log.warning("没能接上 SG-Shop 回收（" + e + "），旋风棒卖箱子不可用");
            }
        }
        ok = good;
    }

    /** SG-Shop 1.3.6 起手续费按玩家算（公会减免），更早的版本所有人一样。 */
    private static Method feeMethod(Class<?> rec) throws NoSuchMethodException {
        try {
            return rec.getDeclaredMethod("remoteFee", Player.class);
        } catch (NoSuchMethodException e) {
            return rec.getDeclaredMethod("remoteFee");
        }
    }

    private static Method acc(Method m) {
        m.setAccessible(true);
        return m;
    }

    boolean available() {
        return ok && shop.isEnabled();
    }

    private Object recycler() throws ReflectiveOperationException {
        return recyclerM.invoke(shop);
    }

    boolean loaded(UUID id) {
        try {
            return (boolean) loadedM.invoke(recycler(), id);
        } catch (ReflectiveOperationException e) {
            return false;
        }
    }

    /** 在主城（free-worlds）以外卖要收远程手续费，和 /hs 一样。 */
    boolean remote(Player p) {
        try {
            @SuppressWarnings("unchecked")
            List<String> free = (List<String>) freeWorldsF.get(settingsM.invoke(shop));
            return free == null || !free.contains(p.getWorld().getName());
        } catch (ReflectiveOperationException e) {
            return true;
        }
    }

    double remoteFee(Player p) {
        try {
            return (double) (feeM.getParameterCount() == 0 ? feeM.invoke(recycler()) : feeM.invoke(recycler(), p));
        } catch (ReflectiveOperationException e) {
            return 0;
        }
    }

    /** 这一组物品能不能回收。 */
    boolean sellable(ItemStack it) {
        try {
            return it != null && !it.getType().isAir() && matchM.invoke(catalogM.invoke(recycler()), it) != null;
        } catch (ReflectiveOperationException e) {
            return false;
        }
    }

    /** 估价（按当前单价，不含手续费）。 */
    Quote quote(List<ItemStack> items) {
        double v = 0;
        int n = 0;
        try {
            Object r = recycler();
            Object cat = catalogM.invoke(r);
            double global = (double) globalM.invoke(r);
            for (ItemStack it : items) {
                Object m = matchM.invoke(cat, it);
                if (m == null) continue;
                Object g = mGroup.invoke(m);
                double qty = it.getAmount() * (double) mCount.invoke(m);
                v += qty * (double) pricePerItemM.invoke(g) * (double) mMult.invoke(m) * (double) dynamicM.invoke(r, g) * global;
                n += it.getAmount();
            }
        } catch (ReflectiveOperationException e) {
            return new Quote(0, 0);
        }
        return new Quote(v, n);
    }

    @SuppressWarnings("unchecked")
    Result sell(Player p, List<ItemStack> items, boolean remote) {
        try {
            Object s = sellM.invoke(recycler(), p, items, remote);
            return new Result((List<ItemStack>) sRejected.invoke(s), (int) sPayout.invoke(s),
                    (double) sFee.invoke(s), (String) sError.invoke(s));
        } catch (ReflectiveOperationException e) {
            return new Result(items, 0, 0, "bridge");
        }
    }
}
