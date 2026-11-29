package dev.twitchpatches.extension.theme;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Builds a minimal resource table that redefines colour resources of one package and type, for a
 * {@code ResourcesLoader}. Layout follows AOSP's ResourceTypes.h; the approach is the one Material
 * Components uses for dynamic colours (ColorResourcesTableCreator, Apache 2.0).
 */
final class ColorTable {
    private ColorTable() { }

    /** @param colors resource id to ARGB; every id must share one package and one type. */
    static byte[] create(String packageName, String typeName, Map<Integer, Integer> colors, Map<Integer, String> names) {
        if (colors.isEmpty()) throw new IllegalArgumentException("No colours.");
        TreeMap<Integer, Integer> sorted = new TreeMap<>(colors);
        int first = sorted.firstKey();
        int packageId = first >>> 24, typeId = first >>> 16 & 0xff;
        for (int id : sorted.keySet())
            if (id >>> 24 != packageId || (id >>> 16 & 0xff) != typeId) throw new IllegalArgumentException("Mixed colour ids.");
        if (typeId == 0 || packageName.length() > 127) throw new IllegalArgumentException("Unsupported colour table.");
        int entryCount = (sorted.lastKey() & 0xffff) + 1;

        List<String> types = new ArrayList<>();
        for (int index = 1; index < typeId; index++) types.add("?" + index);
        types.add(typeName);
        List<String> keys = new ArrayList<>();
        for (int id : sorted.keySet()) keys.add(names.get(id));
        byte[] typePool = stringPool(types), keyPool = stringPool(keys);

        ByteBuffer spec = chunk(0x0202, 16, 16 + entryCount * 4);
        spec.put((byte) typeId).put((byte) 0).putShort((short) 0).putInt(entryCount);
        for (int index = 0; index < entryCount; index++) spec.putInt(0);

        int typeHeader = 8 + 12 + 64, entriesStart = typeHeader + entryCount * 4;
        ByteBuffer type = chunk(0x0201, typeHeader, entriesStart + sorted.size() * 16);
        type.put((byte) typeId).put((byte) 0).putShort((short) 0).putInt(entryCount).putInt(entriesStart);
        type.putInt(64);
        type.position(typeHeader);
        int[] offsets = new int[entryCount];
        java.util.Arrays.fill(offsets, -1);
        int position = 0;
        for (int id : sorted.keySet()) { offsets[id & 0xffff] = position; position += 16; }
        for (int offset : offsets) type.putInt(offset);
        int key = 0;
        for (int value : sorted.values()) {
            type.putShort((short) 8).putShort((short) 0).putInt(key++);
            type.putShort((short) 8).put((byte) 0).put((byte) 0x1c).putInt(value);
        }

        int packageHeader = 288;
        int packageSize = packageHeader + typePool.length + keyPool.length + spec.capacity() + type.capacity();
        ByteBuffer pack = chunk(0x0200, packageHeader, packageSize);
        pack.putInt(packageId);
        for (int index = 0; index < 128; index++) pack.putChar(index < packageName.length() ? packageName.charAt(index) : 0);
        pack.putInt(packageHeader).putInt(0).putInt(packageHeader + typePool.length).putInt(0).putInt(0);
        pack.put(typePool).put(keyPool).put(spec.array()).put(type.array());

        byte[] values = stringPool(new ArrayList<>());
        ByteBuffer table = chunk(0x0002, 12, 12 + values.length + packageSize);
        table.putInt(1).put(values).put(pack.array());
        return table.array();
    }

    private static ByteBuffer chunk(int type, int headerSize, int size) {
        ByteBuffer buffer = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN);
        buffer.putShort((short) type).putShort((short) headerSize).putInt(size);
        return buffer;
    }

    private static byte[] stringPool(List<String> strings) {
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        int[] offsets = new int[strings.size()];
        for (int index = 0; index < strings.size(); index++) {
            byte[] bytes = strings.get(index).getBytes(StandardCharsets.UTF_8);
            int chars = strings.get(index).length();
            if (chars > 127 || bytes.length > 127) throw new IllegalArgumentException("Resource name too long.");
            offsets[index] = data.size();
            data.write(chars);
            data.write(bytes.length);
            data.write(bytes, 0, bytes.length);
            data.write(0);
        }
        while (data.size() % 4 != 0) data.write(0);
        int header = 28, stringsStart = header + offsets.length * 4;
        ByteBuffer pool = chunk(0x0001, header, stringsStart + data.size());
        pool.putInt(offsets.length).putInt(0).putInt(0x100).putInt(stringsStart).putInt(0);
        for (int offset : offsets) pool.putInt(offset);
        pool.put(data.toByteArray());
        return pool.array();
    }
}
