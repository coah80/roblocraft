package com.roblocraft.luau.env;

import com.roblocraft.luau.env.types.RbxEnumItem;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

final class InstanceQuery {
    private static final Pattern NUMBER = Pattern.compile("[-+]?(\\d+\\.?\\d*|\\.\\d+)([eE][-+]?\\d+)?");

    private interface Filter {
        boolean test(Instance x, Instance scope);
    }

    private record Step(boolean direct, Filter[] filters) {}

    private final RbxEnv env;
    private final Args a;
    private final String s;
    private int at;

    private InstanceQuery(RbxEnv env, Args a, String s) {
        this.env = env;
        this.a = a;
        this.s = s;
    }

    static List<Instance> run(RbxEnv env, Instance root, Args a) {
        String text = a.string(1);
        List<Instance> out = new ArrayList<>();
        if (text.isBlank()) return out;
        List<Step[]> items = new InstanceQuery(env, a, text).top();
        List<Instance> all = new ArrayList<>();
        root.descendants(all);
        for (Step[] item : items) {
            for (Instance x : all) {
                if (matches(x, item, item.length - 1, root)) out.add(x);
            }
        }
        return out;
    }

    private static boolean matches(Instance x, Step[] steps, int index, Instance scope) {
        Step step = steps[index];
        for (Filter f : step.filters) {
            if (!f.test(x, scope)) return false;
        }
        Instance p = x.parent;
        if (index == 0) return !step.direct || p == scope;
        if (step.direct) return p != null && p != scope && matches(p, steps, index - 1, scope);
        for (; p != null && p != scope; p = p.parent) {
            if (matches(p, steps, index - 1, scope)) return true;
        }
        return false;
    }

    private static boolean any(Instance root, List<Step[]> items) {
        List<Instance> all = new ArrayList<>();
        root.descendants(all);
        for (Step[] item : items) {
            for (Instance x : all) {
                if (matches(x, item, item.length - 1, root)) return true;
            }
        }
        return false;
    }

    private RuntimeException bad(String message) {
        return a.fail("%s", message);
    }

    private void space() {
        while (!end() && Character.isWhitespace(ch())) at++;
    }

    private boolean end() {
        return at >= s.length();
    }

    private char ch() {
        return s.charAt(at);
    }

    private static boolean wordChar(char c) {
        return c < 128 && (Character.isLetterOrDigit(c) || c == '_' || c == '-');
    }

    private String identifier(String missing) {
        int from = at;
        while (!end() && wordChar(ch())) at++;
        if (from == at) throw bad(missing);
        return s.substring(from, at);
    }

    private List<Step[]> top() {
        List<Step[]> items = list(true);
        if (!end()) throw bad("Unexpected trailing character: '" + ch() + "'");
        return items;
    }

    private List<Step[]> list(boolean leading) {
        List<Step[]> items = new ArrayList<>();
        items.add(item(leading));
        space();
        while (!end() && ch() == ',') {
            at++;
            items.add(item(leading));
            space();
        }
        return items;
    }

    private Step[] item(boolean leading) {
        space();
        if (end()) throw bad("Expected at least one combinator or a filter");
        List<Step> steps = new ArrayList<>();
        boolean direct = false;
        if (ch() == '>') {
            if (!leading) throw bad("Selector cannot start with a combinator here");
            direct = combinator();
        }
        steps.add(new Step(direct, compound()));
        space();
        while (!end() && ch() == '>') {
            direct = combinator();
            steps.add(new Step(direct, compound()));
            space();
        }
        return steps.toArray(Step[]::new);
    }

    private boolean combinator() {
        at++;
        boolean direct = end() || ch() != '>';
        if (!direct) at++;
        return direct;
    }

    private Filter[] compound() {
        List<Filter> out = new ArrayList<>();
        space();
        while (!end()) {
            Filter f = filter();
            if (f == null) break;
            out.add(f);
            space();
        }
        if (out.isEmpty()) throw bad("Expected at least one filter");
        return out.toArray(Filter[]::new);
    }

    private Filter filter() {
        char c = ch();
        if (wordChar(c)) {
            String name = identifier("Expected at least one filter");
            return (x, scope) -> x.isA(name);
        }
        switch (c) {
            case '.': {
                at++;
                String tag = identifier("Expected identifier for a tag name");
                return (x, scope) -> x.tags.contains(tag);
            }
            case '#': {
                at++;
                String name = identifier("Expected identifier for a name");
                return (x, scope) -> name.equals(x.name());
            }
            case '[':
                at++;
                return bracket();
            case ':':
                at++;
                return pseudo();
            case '@':
                throw bad("StyleQuery filters are not allowed");
            default:
                return null;
        }
    }

    private Filter bracket() {
        space();
        if (!end() && ch() == '$') {
            at++;
            String name = identifier("Expected identifier for an attribute name");
            space();
            String value = null;
            if (!end() && ch() == '=') {
                at++;
                value = value("Expected an attribute value");
            }
            close();
            String wanted = value;
            return (x, scope) -> attribute(x, name, wanted);
        }
        String name = identifier("Expected identifier for a property name");
        space();
        if (end() || ch() != '=') throw bad("comparison operator expected after property name");
        at++;
        String wanted = value("Expected a property value");
        close();
        return (x, scope) -> property(x, name, wanted);
    }

    private String value(String missing) {
        space();
        if (end()) throw bad(missing);
        if (ch() == '"') {
            int end = s.indexOf('"', at + 1);
            if (end < 0) throw bad("Expected '\"' to complete a string literal");
            String text = s.substring(at + 1, end);
            at = end + 1;
            return text;
        }
        int from = at;
        while (!end() && (wordChar(ch()) || ch() == '.')) at++;
        if (from == at) throw bad(missing);
        return s.substring(from, at);
    }

    private void close() {
        space();
        if (end() || ch() != ']') throw bad("Expected ']' to complete a property filter");
        at++;
    }

    private Filter pseudo() {
        String name = identifier("Expected identifier for a pseudo-class name");
        boolean not = name.equals("not");
        if (!not && !name.equals("has")) throw bad("Pseudo-class '" + name + "' filter is not supported");
        space();
        if (end() || ch() != '(') throw bad("'(' expected after '" + name + "'");
        at++;
        List<Step[]> inner = list(!not);
        space();
        if (end() || ch() != ')') throw bad("Expected ')' to complete a '" + name + "' filter");
        at++;
        if (!not) return (x, scope) -> any(x, inner);
        return (x, scope) -> {
            for (Step[] item : inner) {
                if (matches(x, item, item.length - 1, scope)) return false;
            }
            return true;
        };
    }

    private boolean attribute(Instance x, String name, String wanted) {
        Object v = x.getAttribute(name);
        if (v == null) return false;
        if (wanted == null) return true;
        Boolean same = compare(v, wanted, "attribute", name);
        if (same != null) return same;
        throw a.fail("Attribute %s of type %s is not supported for comparison", name, studioType(RbxEnv.typeName(a.L, v)));
    }

    private boolean property(Instance x, String name, String wanted) {
        if (!(x.cls.member(name) instanceof ClassDesc.Property p) || !p.scriptable) return false;
        Object v = p.getter.get(env, x);
        Boolean same = v == null ? null : compare(v, wanted, "property", name);
        if (same != null) return same;
        if (v == null && !p.type.equals("Instance")) return false;
        throw a.fail("Property %s of type %s is not supported for comparison", name, studioType(p.type));
    }

    private Boolean compare(Object v, String wanted, String kind, String name) {
        if (v instanceof Boolean b) return wanted.equals(b ? "true" : "false");
        if (v instanceof String text) return text.equals(wanted);
        if (v instanceof Number n) {
            if (!NUMBER.matcher(wanted).matches()) throw a.fail("Cannot compare numerical %s %s to a value '%s'", kind, name, wanted);
            return n.doubleValue() == Double.parseDouble(wanted);
        }
        RbxEnumItem item = RbxEnumItem.from(v);
        return item == null ? null : item.name.equals(wanted);
    }

    private static String studioType(String type) {
        return switch (type) {
            case "CFrame" -> "CoordinateFrame";
            case "Instance" -> "RefType";
            default -> type;
        };
    }
}
