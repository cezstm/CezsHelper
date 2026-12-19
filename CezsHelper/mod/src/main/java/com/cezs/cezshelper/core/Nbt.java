package com.cezs.cezshelper.core;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.*;
import java.util.zip.GZIPInputStream;

/** Minimal NBT reader for Hypixel's base64+gzip "item_bytes". Compounds become Map, lists become List. */
public final class Nbt {
    private Nbt() {}

    public static Object readBase64Gzip(String b64) throws IOException {
        byte[] raw = Base64.getDecoder().decode(b64);
        try (DataInputStream in = new DataInputStream(new GZIPInputStream(new ByteArrayInputStream(raw)))) {
            byte type = in.readByte();
            in.readUTF();
            return payload(in, type);
        }
    }

    private static Object payload(DataInputStream in, byte t) throws IOException {
        switch (t) {
            case 1: return (int) in.readByte();
            case 2: return (int) in.readShort();
            case 3: return in.readInt();
            case 4: return in.readLong();
            case 5: return (double) in.readFloat();
            case 6: return in.readDouble();
            case 7: { int n = in.readInt(); in.skipNBytes(n); return null; }
            case 8: return in.readUTF();
            case 9: {
                byte et = in.readByte(); int n = in.readInt();
                List<Object> l = new ArrayList<>(Math.max(0, n));
                for (int i = 0; i < n; i++) l.add(payload(in, et));
                return l;
            }
            case 10: {
                Map<String, Object> m = new HashMap<>();
                for (;;) {
                    byte tt = in.readByte();
                    if (tt == 0) break;
                    String k = in.readUTF();
                    m.put(k, payload(in, tt));
                }
                return m;
            }
            case 11: { int n = in.readInt(); in.skipNBytes(4L * n); return null; }
            case 12: { int n = in.readInt(); in.skipNBytes(8L * n); return null; }
            default: throw new IOException("Bad NBT tag " + t);
        }
    }

    @SuppressWarnings("unchecked")
    public static String displayName(Object root) {
        try {
            Map<String, Object> r = (Map<String, Object>) root;
            Map<String, Object> item = (Map<String, Object>) ((List<Object>) r.get("i")).get(0);
            Map<String, Object> disp = (Map<String, Object>) ((Map<String, Object>) item.get("tag")).get("display");
            return String.valueOf(disp.get("Name"));
        } catch (Exception e) {
            return "";
        }
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> extraAttributes(Object root) {
        try {
            Map<String, Object> r = (Map<String, Object>) root;
            Map<String, Object> item = (Map<String, Object>) ((List<Object>) r.get("i")).get(0);
            Map<String, Object> tag = (Map<String, Object>) item.get("tag");
            Map<String, Object> ea = (Map<String, Object>) tag.get("ExtraAttributes");
            return ea != null ? ea : Map.of();
        } catch (Exception e) {
            return Map.of();
        }
    }
}
