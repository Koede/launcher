package dev.koede.perigee;

import java.util.Locale;

/** A small calculator for the search box. Angles are in radians unless written with a degree sign or "deg". */
final class Calc {
    private final String s;
    private int i;

    private Calc(String s) { this.s = s; }

    /** The result, or null if the text is not a sum. */
    static String solve(String in) {
        String t = in.toLowerCase(Locale.ROOT).replace("×", "*").replace("÷", "/").replace("−", "-").replace("π", "pi").replace("√", "sqrt").replace("°", "deg").replace(" ", "").replace(",", "");
        if (t.endsWith("=")) t = t.substring(0, t.length() - 1);
        boolean sum = t.matches(".*\\d.*") && t.matches(".*([-+*/^%(!]|sqrt|sin|cos|tan|ln|log|exp|pi|deg).*");
        if (!sum && !t.matches(".*(sqrt|sin|cos|tan|ln|log|exp)\\(.+")) return null;
        try {
            Calc c = new Calc(t);
            double v = c.sum();
            if (c.i != t.length() || Double.isNaN(v) || Double.isInfinite(v)) return null;
            if (v == Math.rint(v) && Math.abs(v) < 1e15) return String.format(Locale.US, "%,d", (long) v);
            if (Math.abs(v) >= 1e12 || Math.abs(v) < 1e-5) return String.format(Locale.US, "%.8e", v).replaceAll("0+e", "e").replace(".e", "e").replaceAll("e([+-])0*(\\d)", "e$1$2").replace("e+", "e");
            return String.format(Locale.US, "%,.10f", v).replaceAll("0+$", "").replaceAll("\\.$", "");
        } catch (RuntimeException e) { return null; }
    }

    private boolean eat(String t) {
        if (!s.startsWith(t, i)) return false;
        i += t.length();
        return true;
    }

    private double sum() {
        double v = product();
        while (true) {
            if (eat("+")) v += product(); else if (eat("-")) v -= product(); else return v;
        }
    }

    private double product() {
        double v = signed();
        while (true) {
            if (s.startsWith("**", i)) return v;
            if (eat("*")) v *= signed();
            else if (eat("/")) v /= signed();
            else if (i < s.length() && (s.charAt(i) == '(' || Character.isLetter(s.charAt(i)))) v *= power(); // 2pi, 3(4)
            else return v;
        }
    }

    private double signed() {
        if (eat("-")) return -signed();
        if (eat("+")) return signed();
        return power();
    }

    private double power() {
        double v = atom();
        while (true) {
            if (eat("%")) v /= 100;
            else if (eat("deg")) v = Math.toRadians(v);
            else if (eat("!")) { double f = 1; for (int n = 2; n <= Math.min(171, v); n++) f *= n; v = f; }
            else break;
        }
        return eat("^") || eat("**") ? Math.pow(v, signed()) : v;
    }

    private double atom() {
        if (eat("(")) {
            double v = sum();
            if (!eat(")") && i != s.length()) throw new IllegalStateException();
            return v;
        }
        String[] f = {"sqrt", "asin", "acos", "atan", "sin", "cos", "tan", "exp", "ln", "log"};
        for (String n : f) if (eat(n)) {
            double v = i < s.length() && s.charAt(i) == '(' ? atom() : power();
            switch (n) {
                case "sqrt": return Math.sqrt(v);
                case "asin": return Math.asin(v);
                case "acos": return Math.acos(v);
                case "atan": return Math.atan(v);
                case "sin": return clean(Math.sin(v));
                case "cos": return clean(Math.cos(v));
                case "tan": return clean(Math.tan(v));
                case "exp": return Math.exp(v);
                case "ln": return Math.log(v);
                default: return Math.log10(v);
            }
        }
        if (eat("pi")) return Math.PI;
        int a = i;
        while (i < s.length() && (Character.isDigit(s.charAt(i)) || s.charAt(i) == '.')) i++;
        if (a == i) {
            if (eat("e")) return Math.E;
            throw new IllegalStateException();
        }
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("e[+-]?\\d+").matcher(s);
        if (m.find(i) && m.start() == i) i = m.end();
        return Double.parseDouble(s.substring(a, i));
    }

    private static double clean(double v) { return Math.abs(v - Math.rint(v)) < 1e-15 ? Math.rint(v) : v; }
}
