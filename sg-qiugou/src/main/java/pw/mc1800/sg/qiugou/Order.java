package pw.mc1800.sg.qiugou;

import org.bukkit.inventory.ItemStack;

import java.util.UUID;

/** 一条求购。escrow = 还押着的货款 = remaining × price。 */
final class Order {
    final String id;
    final UUID buyer;
    final String buyerName;
    final ItemStack template; // 数量 1
    final double price;
    final int total;
    int remaining;
    final long created;
    final long expires;

    Order(String id, UUID buyer, String buyerName, ItemStack template, double price, int total, int remaining,
          long created, long expires) {
        this.id = id;
        this.buyer = buyer;
        this.buyerName = buyerName;
        this.template = template;
        this.price = price;
        this.total = total;
        this.remaining = remaining;
        this.created = created;
        this.expires = expires;
    }

    double escrow() {
        return Money.round(remaining * price);
    }
}
