package dev.sbvalue.mc;

import com.google.gson.Gson;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Converts NBT into plain Java maps/lists/numbers/strings for the Minecraft-free estimator. */
final class NbtMaps {
    private static final Gson GSON = new Gson();

    private NbtMaps() { }

    /** Hypixel item data; ExtraAttributes is flattened in if present. petInfo (a JSON string) is parsed. */
    static Map<String, Object> itemData(CompoundTag tag) {
        Map<String, Object> out = toMap(tag);
        if (out.get("ExtraAttributes") instanceof Map<?, ?> ea) {
            for (Map.Entry<?, ?> e : ea.entrySet()) out.putIfAbsent(String.valueOf(e.getKey()), e.getValue());
        }
        if (out.get("petInfo") instanceof String json) {
            try {
                Map<?, ?> parsed = GSON.fromJson(json, Map.class);
                if (parsed != null) out.put("petInfo", parsed);
            } catch (RuntimeException ignored) { }
        }
        return out;
    }

    static Map<String, Object> toMap(CompoundTag tag) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (String key : tag.keySet()) out.put(key, convert(tag.get(key)));
        return out;
    }

    private static Object convert(Tag tag) {
        if (tag instanceof CompoundTag c) return toMap(c);
        if (tag instanceof ListTag l) {
            List<Object> list = new ArrayList<>(l.size());
            for (Tag t : l) list.add(convert(t));
            return list;
        }
        if (tag instanceof StringTag s) return s.value();
        if (tag instanceof NumericTag n) return n.box();
        return tag == null ? null : tag.toString();
    }
}
