package securebank.web;

import java.math.BigDecimal;
import java.time.temporal.TemporalAccessor;
import java.util.Map;

/** Small, output-only JSON encoder. Requests use URL-encoded form data. */
final class Json {
    private Json() {}
    static String encode(Object o) {
        if (o == null) return "null";
        if (o instanceof String || o instanceof Enum<?> || o instanceof TemporalAccessor || o instanceof BigDecimal)
            return quote(o.toString());
        if (o instanceof Boolean || o instanceof Number) return o.toString();
        if (o instanceof Map<?,?> map) {
            StringBuilder b = new StringBuilder("{");
            for (var e: map.entrySet()) {
                if (b.length()>1) b.append(',');
                b.append(quote((String)e.getKey())).append(':').append(encode(e.getValue()));
            }
            return b.append('}').toString();
        }
        if (o instanceof Iterable<?> iterable) {
            StringBuilder b = new StringBuilder("[");
            for (Object element: iterable) {
                if (b.length()>1) b.append(',');
                b.append(encode(element));
            }
            return b.append(']').toString();
        }
        throw new IllegalArgumentException("Unsupported JSON value");
    }
    private static String quote(String s) {
        StringBuilder b = new StringBuilder("\"");
        for(int i=0;i<s.length();i++) {
            char c=s.charAt(i);
            switch(c) {
                case '"' -> b.append("\\\"");
                case '\\' -> b.append("\\\\");
                case '\n' -> b.append("\\n");
                case '\r' -> b.append("\\r");
                case '\t' -> b.append("\\t");
                default -> { if(c<32) b.append(String.format("\\u%04x",(int)c)); else b.append(c); }
            }
        }
        return b.append('"').toString();
    }
}
