package pw.mc1800.sg.qiugou;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;

/** orders.yml：求购单 + 每个收购人的待领取物品。每次改动立刻写盘（数据量很小）。 */
final class Store {
    private final File file;
    private final Logger log;
    final Map<String, Order> orders = new LinkedHashMap<>();
    final Map<UUID, List<ItemStack>> mailbox = new LinkedHashMap<>();
    private long seq;

    Store(File file, Logger log) {
        this.file = file;
        this.log = log;
    }

    void load() {
        orders.clear();
        mailbox.clear();
        if (!file.exists()) {
            return;
        }
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        seq = y.getLong("seq");
        ConfigurationSection os = y.getConfigurationSection("orders");
        if (os != null) {
            for (String id : os.getKeys(false)) {
                ConfigurationSection s = os.getConfigurationSection(id);
                ItemStack t = s.getItemStack("item");
                if (t == null) {
                    log.warning("求购 " + id + " 的物品读不出来，跳过（货款 " + s.getDouble("price") * s.getInt("remaining") + " 未退，请手动处理）");
                    continue;
                }
                orders.put(id, new Order(id, UUID.fromString(s.getString("buyer")), s.getString("buyer-name"), t,
                        s.getDouble("price"), s.getInt("total"), s.getInt("remaining"),
                        s.getLong("created"), s.getLong("expires"),
                        s.getDouble("tax-rate", 0), s.getDouble("tax-held", 0)));
            }
        }
        ConfigurationSection ms = y.getConfigurationSection("mailbox");
        if (ms != null) {
            for (String k : ms.getKeys(false)) {
                List<ItemStack> list = new ArrayList<>();
                for (Object o : ms.getList(k, List.of())) {
                    if (o instanceof ItemStack is) {
                        list.add(is);
                    }
                }
                if (!list.isEmpty()) {
                    mailbox.put(UUID.fromString(k), list);
                }
            }
        }
    }

    void save() {
        YamlConfiguration y = new YamlConfiguration();
        y.set("seq", seq);
        for (Order o : orders.values()) {
            String p = "orders." + o.id + ".";
            y.set(p + "buyer", o.buyer.toString());
            y.set(p + "buyer-name", o.buyerName);
            y.set(p + "item", o.template);
            y.set(p + "price", o.price);
            y.set(p + "total", o.total);
            y.set(p + "remaining", o.remaining);
            y.set(p + "created", o.created);
            y.set(p + "expires", o.expires);
            y.set(p + "tax-rate", o.taxRate);
            y.set(p + "tax-held", o.taxHeld);
        }
        for (Map.Entry<UUID, List<ItemStack>> e : mailbox.entrySet()) {
            if (!e.getValue().isEmpty()) {
                y.set("mailbox." + e.getKey(), e.getValue());
            }
        }
        try {
            File tmp = new File(file.getParentFile(), file.getName() + ".tmp");
            y.save(tmp);
            if (!tmp.renameTo(file)) {
                java.nio.file.Files.move(tmp.toPath(), file.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException ex) {
            log.severe("保存 orders.yml 失败：" + ex.getMessage());
        }
    }

    String nextId() {
        return "q" + (++seq);
    }

    long countOf(UUID buyer) {
        return orders.values().stream().filter(o -> o.buyer.equals(buyer)).count();
    }

    Collection<Order> all() {
        return orders.values();
    }

    /** 往收购人的待领取里加货，按最大堆叠拆好。 */
    void mail(UUID to, ItemStack template, int amount) {
        List<ItemStack> list = mailbox.computeIfAbsent(to, k -> new ArrayList<>());
        int max = Math.max(1, template.getMaxStackSize());
        while (amount > 0) {
            int n = Math.min(max, amount);
            ItemStack s = template.clone();
            s.setAmount(n);
            list.add(s);
            amount -= n;
        }
    }

    int mailCount(UUID who) {
        List<ItemStack> l = mailbox.get(who);
        if (l == null) {
            return 0;
        }
        int n = 0;
        for (ItemStack s : l) {
            n += s.getAmount();
        }
        return n;
    }
}
