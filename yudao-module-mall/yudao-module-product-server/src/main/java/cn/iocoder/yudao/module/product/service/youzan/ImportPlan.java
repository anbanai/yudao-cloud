package cn.iocoder.yudao.module.product.service.youzan;

import java.math.BigDecimal;
import java.util.*;
import java.util.function.Function;

public final class ImportPlan {
    private ImportPlan() {}

    public record Key(String product, String sku) {}
    public record Item(Key key, String name, String specification, Integer cents, Integer stock, Map<String,String> hints) {
        public List<String> groupNames() {
            String source = hints == null ? "" : hints.getOrDefault("商品分组", "");
            return Arrays.stream(source.split(";", -1)).map(String::strip)
                    .filter(name -> !name.isEmpty()).distinct().toList();
        }
    }
    public record Row(int number, Item item, String error) {}
    public record Existing(Item source, Long mallSku, Integer price, Integer stock) {}
    public record Line(Row row, String action, Existing before) {}

    private static boolean sameSource(Item first, Item second) {
        if (!Objects.equals(first.key(), second.key()) || !Objects.equals(first.name(), second.name())
                || !Objects.equals(first.specification(), second.specification())
                || !Objects.equals(first.cents(), second.cents()) || !Objects.equals(first.stock(), second.stock())) {
            return false;
        }
        Map<String, String> firstHints = new HashMap<>(first.hints() == null ? Map.of() : first.hints());
        Map<String, String> secondHints = new HashMap<>(second.hints() == null ? Map.of() : second.hints());
        firstHints.remove("商品分组");
        secondHints.remove("商品分组");
        return firstHints.equals(secondHints);
    }

    public static int cents(String yuan) {
        if (!yuan.matches("[0-9]{1,10}(\\.[0-9]{1,2})?")) throw new IllegalArgumentException();
        return new BigDecimal(yuan).movePointRight(2).intValueExact();
    }

    public static int stock(String units) {
        if (!units.matches("[0-9]{1,10}")) throw new IllegalArgumentException();
        return Integer.parseInt(units);
    }

    public static List<Line> evaluate(List<Row> rows, Function<Key,Existing> lookup) {
        Map<Key, Item> first = new HashMap<>();
        Set<Key> conflicts = new HashSet<>();
        for (Row row : rows) {
            if (row.item == null) continue;
            Item prev = first.putIfAbsent(row.item.key, row.item);
            if (prev != null && !sameSource(prev, row.item)) conflicts.add(row.item.key);
        }
        Set<Key> seen = new HashSet<>();
        List<Line> lines = new ArrayList<>();
        for (Row row : rows) {
            Item item = row.item;
            Existing before = null;
            String action;
            if (item == null) action = "ERROR";
            else if (conflicts.contains(item.key)) action = "CONFLICT";
            else if (!seen.add(item.key)) action = "DUPLICATE";
            else {
                before = lookup.apply(item.key);
                if (before == null) action = "PENDING";
                else if (!Objects.equals(before.price, item.cents) || !Objects.equals(before.stock, item.stock)) action = "DIFFERENCE";
                else action = sameSource(before.source, item) ? "DUPLICATE" : "CONFLICT";
            }
            lines.add(new Line(row, action, before));
        }
        return List.copyOf(lines);
    }
}
