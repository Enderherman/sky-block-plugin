package pw.mc1800.sg.qiugou;

import org.bukkit.inventory.ItemStack;

import java.util.UUID;

/** 一条求购。escrow = 还押着的货款 = remaining × price；taxHeld = 发布时预收、还没用掉的手续费。 */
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
    final double taxRate;
    double taxHeld;

    Order(String id, UUID buyer, String buyerName, ItemStack template, double price, int total, int remaining,
          long created, long expires, double taxRate, double taxHeld) {
        this.id = id;
        this.buyer = buyer;
        this.buyerName = buyerName;
        this.template = template;
        this.price = price;
        this.total = total;
        this.remaining = remaining;
        this.created = created;
        this.expires = expires;
        this.taxRate = taxRate;
        this.taxHeld = taxHeld;
    }

    /** 交了 n 个后从预收手续费里用掉的部分；收满时用掉剩下的全部。 */
    double takeTax(int n) {
        double used = remaining - n <= 0 ? taxHeld : Math.min(taxHeld, Money.round(n * price * taxRate));
        taxHeld = Money.round(taxHeld - used);
        return used;
    }

    double escrow() {
        return Money.round(remaining * price);
    }
}
