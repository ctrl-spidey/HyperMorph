package dev.spider.hypermorph.fx;

import java.util.ArrayList;
import java.util.List;

/** 0 is the original Home item, ~itemId denotes another Home item.
 * Positive IDs are AppWidgets allocated explicitly by our picker. */
final class StackOrder {
    final List<Long> members = new ArrayList<>();
    long top;

    StackOrder(String saved, int legacyPage, long selected) {
        for (String token : saved.split(",")) {
            try {
                long id = Long.parseLong(token);
                if (id <= Integer.MAX_VALUE && !members.contains(id)) members.add(id);
            } catch (NumberFormatException ignored) {}
        }
        if (!members.contains(0L)) members.add(0, 0L);
        top = members.contains(selected) ? selected : members.get(Math.max(0, Math.min(members.size()-1, legacyPage)));
    }

    boolean add(long id) {
        if (members.size() >= FreeGridMath.STACK_LIMIT || members.contains(id) || id > Integer.MAX_VALUE) return false;
        members.add(id);
        top = id;
        return true;
    }

    void move(int from, int to) {
        if (from >= 0 && from < members.size() && to >= 0 && to < members.size())
            members.add(to, members.remove(from));
    }

    void remove(long id) {
        if (id == 0) return;
        int pos = members.indexOf(id);
        if (pos < 0) return;
        members.remove(pos);
        if (top == id) top = members.get(pos % members.size());
    }

    String encode(boolean ownedOnly) {
        StringBuilder out = new StringBuilder();
        for (long id : members) {
            if (ownedOnly && id <= 0) continue;
            if (out.length() > 0) out.append(',');
            out.append(id);
        }
        return out.toString();
    }
}
