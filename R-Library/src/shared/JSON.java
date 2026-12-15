package shared;

import java.util.*;

public class JSON {
    public static String stringify(Object obj) {
        if (obj == null) return "null";
        if (obj instanceof String) {
            return "\"" + escape((String) obj) + "\"";
        }
        if (obj instanceof Character) {
            return "\"" + escape(String.valueOf(obj)) + "\"";
        }
        if (obj instanceof Boolean || obj instanceof Number) {
            return obj.toString();
        }
        if (obj instanceof Map) {
            StringBuilder sb = new StringBuilder("{");
            Map<?, ?> map = (Map<?, ?>) obj;
            boolean first = true;
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                if (!first) sb.append(",");
                first = false;
                sb.append(stringify(entry.getKey().toString())).append(":").append(stringify(entry.getValue()));
            }
            sb.append("}");
            return sb.toString();
        }
        if (obj instanceof Collection) {
            StringBuilder sb = new StringBuilder("[");
            Collection<?> col = (Collection<?>) obj;
            boolean first = true;
            for (Object item : col) {
                if (!first) sb.append(",");
                first = false;
                sb.append(stringify(item));
            }
            sb.append("]");
            return sb.toString();
        }
        if (obj instanceof Object[]) {
            StringBuilder sb = new StringBuilder("[");
            Object[] arr = (Object[]) obj;
            boolean first = true;
            for (Object item : arr) {
                if (!first) sb.append(",");
                first = false;
                sb.append(stringify(item));
            }
            sb.append("]");
            return sb.toString();
        }
        // Fallback
        return "\"" + escape(obj.toString()) + "\"";
    }

    private static String escape(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            switch (ch) {
                case '"': sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\b': sb.append("\\b"); break;
                case '\f': sb.append("\\f"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                default:
                    if (ch < ' ') {
                        String t = "000" + Integer.toHexString(ch);
                        sb.append("\\u").append(t.substring(t.length() - 4));
                    } else {
                        sb.append(ch);
                    }
            }
        }
        return sb.toString();
    }

    public static Object parse(String json) {
        if (json == null) return null;
        json = json.trim();
        if (json.isEmpty()) return null;
        int[] index = new int[]{0};
        return parseValue(json, index);
    }

    private static Object parseValue(String s, int[] idx) {
        skipWhitespace(s, idx);
        if (idx[0] >= s.length()) return null;
        char c = s.charAt(idx[0]);
        if (c == '{') {
            return parseObject(s, idx);
        } else if (c == '[') {
            return parseArray(s, idx);
        } else if (c == '"') {
            return parseString(s, idx);
        } else if (c == 't' || c == 'f') {
            return parseBoolean(s, idx);
        } else if (c == 'n') {
            return parseNull(s, idx);
        } else {
            return parseNumber(s, idx);
        }
    }

    private static Map<String, Object> parseObject(String s, int[] idx) {
        Map<String, Object> map = new LinkedHashMap<>();
        idx[0]++; // Skip '{'
        skipWhitespace(s, idx);
        if (idx[0] < s.length() && s.charAt(idx[0]) == '}') {
            idx[0]++; // Skip '}'
            return map;
        }
        while (idx[0] < s.length()) {
            skipWhitespace(s, idx);
            if (s.charAt(idx[0]) != '"') {
                throw new RuntimeException("Expected double quote for key in JSON object at index " + idx[0]);
            }
            String key = parseString(s, idx);
            skipWhitespace(s, idx);
            if (idx[0] >= s.length() || s.charAt(idx[0]) != ':') {
                throw new RuntimeException("Expected ':' in JSON object at index " + idx[0]);
            }
            idx[0]++; // Skip ':'
            Object val = parseValue(s, idx);
            map.put(key, val);
            skipWhitespace(s, idx);
            if (idx[0] >= s.length()) {
                throw new RuntimeException("Unterminated JSON object");
            }
            char c = s.charAt(idx[0]);
            if (c == '}') {
                idx[0]++; // Skip '}'
                break;
            } else if (c == ',') {
                idx[0]++; // Skip ','
            } else {
                throw new RuntimeException("Expected ',' or '}' in JSON object at index " + idx[0]);
            }
        }
        return map;
    }

    private static List<Object> parseArray(String s, int[] idx) {
        List<Object> list = new ArrayList<>();
        idx[0]++; // Skip '['
        skipWhitespace(s, idx);
        if (idx[0] < s.length() && s.charAt(idx[0]) == ']') {
            idx[0]++; // Skip ']'
            return list;
        }
        while (idx[0] < s.length()) {
            Object val = parseValue(s, idx);
            list.add(val);
            skipWhitespace(s, idx);
            if (idx[0] >= s.length()) {
                throw new RuntimeException("Unterminated JSON array");
            }
            char c = s.charAt(idx[0]);
            if (c == ']') {
                idx[0]++; // Skip ']'
                break;
            } else if (c == ',') {
                idx[0]++; // Skip ','
            } else {
                throw new RuntimeException("Expected ',' or ']' in JSON array at index " + idx[0]);
            }
        }
        return list;
    }

    private static String parseString(String s, int[] idx) {
        idx[0]++; // Skip starting quote
        StringBuilder sb = new StringBuilder();
        while (idx[0] < s.length()) {
            char c = s.charAt(idx[0]);
            if (c == '"') {
                idx[0]++; // Skip ending quote
                return sb.toString();
            } else if (c == '\\') {
                idx[0]++;
                if (idx[0] >= s.length()) throw new RuntimeException("Unterminated escape sequence");
                char esc = s.charAt(idx[0]);
                switch (esc) {
                    case '"': sb.append('"'); break;
                    case '\\': sb.append('\\'); break;
                    case '/': sb.append('/'); break;
                    case 'b': sb.append('\b'); break;
                    case 'f': sb.append('\f'); break;
                    case 'n': sb.append('\n'); break;
                    case 'r': sb.append('\r'); break;
                    case 't': sb.append('\t'); break;
                    case 'u':
                        if (idx[0] + 4 >= s.length()) throw new RuntimeException("Invalid unicode escape sequence");
                        String hex = s.substring(idx[0] + 1, idx[0] + 5);
                        sb.append((char) Integer.parseInt(hex, 16));
                        idx[0] += 4;
                        break;
                    default:
                        sb.append(esc);
                }
            } else {
                sb.append(c);
            }
            idx[0]++;
        }
        throw new RuntimeException("Unterminated string in JSON");
    }

    private static Boolean parseBoolean(String s, int[] idx) {
        if (s.startsWith("true", idx[0])) {
            idx[0] += 4;
            return true;
        } else if (s.startsWith("false", idx[0])) {
            idx[0] += 5;
            return false;
        }
        throw new RuntimeException("Expected boolean at index " + idx[0]);
    }

    private static Object parseNull(String s, int[] idx) {
        if (s.startsWith("null", idx[0])) {
            idx[0] += 4;
            return null;
        }
        throw new RuntimeException("Expected null at index " + idx[0]);
    }

    private static Number parseNumber(String s, int[] idx) {
        int start = idx[0];
        if (idx[0] < s.length() && s.charAt(idx[0]) == '-') idx[0]++;
        while (idx[0] < s.length()) {
            char c = s.charAt(idx[0]);
            if (Character.isDigit(c) || c == '.' || c == 'e' || c == 'E' || c == '+' || c == '-') {
                idx[0]++;
            } else {
                break;
            }
        }
        String val = s.substring(start, idx[0]);
        if (val.contains(".") || val.contains("e") || val.contains("E")) {
            return Double.parseDouble(val);
        } else {
            return Long.parseLong(val);
        }
    }

    private static void skipWhitespace(String s, int[] idx) {
        while (idx[0] < s.length()) {
            char c = s.charAt(idx[0]);
            if (c == ' ' || c == '\t' || c == '\n' || c == '\r') {
                idx[0]++;
            } else {
                break;
            }
        }
    }
}
