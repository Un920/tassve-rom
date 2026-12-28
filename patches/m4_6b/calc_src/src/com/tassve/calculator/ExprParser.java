package com.tassve.calculator;

/**
 * Pure Java recursive-descent expression parser for TassVECalculator M4.6B.
 * Supports +, -, *, /, %, ! (factorial), ^ (right-associative), parentheses,
 * implicit multiplication, unary +/-, constants pi/e, and trig/log/sqrt (degrees).
 */
final class ExprParser {
    static final class EvalException extends Exception {
        EvalException(String msg) { super(msg); }
    }

    private final String mInput;
    private int mPos;

    private ExprParser(String input) { mInput = input; }

    static double evaluate(String raw, boolean autoCloseParens) throws EvalException {
        if (raw == null) throw new EvalException("Empty");
        String s = raw.replace('\u00d7', '*').replace('\u00f7', '/')
                .replace('\u2212', '-').replace('\u03c0', 'p')
                .replace('\u221a', 'r').replace(",", "").trim();
        if (s.length() == 0) throw new EvalException("Empty");

        if (autoCloseParens) {
            int open = 0;
            for (int i = 0; i < s.length(); i++) {
                char c = s.charAt(i);
                if (c == '(') open++;
                else if (c == ')' && open > 0) open--;
            }
            StringBuilder sb = new StringBuilder(s);
            while (open-- > 0) sb.append(')');
            s = sb.toString();
        }

        ExprParser p = new ExprParser(s);
        double val = p.parseExpr();
        p.skipSpaces();
        if (p.mPos < p.mInput.length()) throw new EvalException("Syntax error");
        if (Double.isNaN(val) || Double.isInfinite(val)) throw new EvalException("Math error");
        return val;
    }

    static String format(double v) {
        if (Double.isNaN(v) || Double.isInfinite(v)) return "Error";
        if (Math.abs(v) < 1e-12) return "0";
        double ri = Math.rint(v);
        if (Math.abs(v) < 1e14 && Math.abs(v - ri) < 1e-11 * Math.max(1.0, Math.abs(v))) {
            return Long.toString((long) ri);
        }
        String s = String.format(java.util.Locale.US, "%.10g", v);
        if (s.indexOf('e') < 0 && s.indexOf('E') < 0 && s.indexOf('.') >= 0) {
            int end = s.length();
            while (end > 0 && s.charAt(end - 1) == '0') end--;
            if (end > 0 && s.charAt(end - 1) == '.') end--;
            s = s.substring(0, end);
        }
        return s.equals("-0") ? "0" : s;
    }

    private void skipSpaces() { while (mPos < mInput.length() && mInput.charAt(mPos) == ' ') mPos++; }
    private boolean match(char c) {
        skipSpaces();
        if (mPos < mInput.length() && mInput.charAt(mPos) == c) { mPos++; return true; }
        return false;
    }
    private char peek() { skipSpaces(); return mPos < mInput.length() ? mInput.charAt(mPos) : '\0'; }

    private double parseExpr() throws EvalException {
        double v = parseTerm();
        while (true) {
            if (match('+')) v += parseTerm();
            else if (match('-')) v -= parseTerm();
            else break;
        }
        return v;
    }

    private double parseTerm() throws EvalException {
        double v = parseUnary();
        while (true) {
            if (match('*')) v *= parseUnary();
            else if (match('/')) {
                double d = parseUnary();
                if (d == 0.0) throw new EvalException("Can't divide by 0");
                v /= d;
            } else {
                char c = peek();
                if (c == '(' || c == 'p' || c == 'e' || c == 'r' || (c >= 'a' && c <= 'z')) v *= parseUnary();
                else break;
            }
        }
        return v;
    }

    private double parseUnary() throws EvalException {
        if (match('+')) return parseUnary();
        if (match('-')) return -parseUnary();
        return parsePower();
    }

    private double parsePower() throws EvalException {
        double base = parsePostfix();
        if (match('^')) {
            double res = Math.pow(base, parseUnary());
            if (Double.isNaN(res) || Double.isInfinite(res)) throw new EvalException("Math error");
            return res;
        }
        return base;
    }

    private double parsePostfix() throws EvalException {
        double v = parsePrimary();
        while (true) {
            if (match('%')) v /= 100.0;
            else if (match('!')) v = factorial(v);
            else break;
        }
        return v;
    }

    private static double factorial(double x) throws EvalException {
        if (x < 0 || x > 170 || Math.abs(x - Math.rint(x)) > 1e-9) throw new EvalException("Invalid !");
        int n = (int) Math.rint(x);
        double r = 1.0;
        for (int i = 2; i <= n; i++) r *= i;
        return r;
    }

    private double parsePrimary() throws EvalException {
        skipSpaces();
        if (mPos >= mInput.length()) throw new EvalException("Incomplete");
        char c = mInput.charAt(mPos);
        if (c == '(') {
            mPos++;
            double v = parseExpr();
            if (!match(')')) throw new EvalException("Missing )");
            return v;
        }
        if (c == 'p') { mPos++; return Math.PI; }
        if (c == 'e' && (mPos + 1 >= mInput.length() || !Character.isLetter(mInput.charAt(mPos + 1)))) {
            mPos++; return Math.E;
        }
        if (c == 'r') {
            mPos++;
            double a = parseUnary();
            if (a < 0) throw new EvalException("Invalid root");
            return Math.sqrt(a);
        }
        if ((c >= '0' && c <= '9') || c == '.') {
            int st = mPos; boolean dot = false;
            while (mPos < mInput.length()) {
                char ch = mInput.charAt(mPos);
                if (ch >= '0' && ch <= '9') mPos++;
                else if (ch == '.' && !dot) { dot = true; mPos++; }
                else break;
            }
            String num = mInput.substring(st, mPos);
            if (".".equals(num)) throw new EvalException("Invalid number");
            return Double.parseDouble(num);
        }
        if (c >= 'a' && c <= 'z') {
            int st = mPos;
            while (mPos < mInput.length() && Character.isLetter(mInput.charAt(mPos))) mPos++;
            String fn = mInput.substring(st, mPos);
            double a = parseUnary();
            if ("sin".equals(fn)) return Math.sin(Math.toRadians(a));
            if ("cos".equals(fn)) return Math.cos(Math.toRadians(a));
            if ("tan".equals(fn)) {
                double rad = Math.toRadians(a);
                if (Math.abs(Math.cos(rad)) < 1e-12) throw new EvalException("Undefined");
                return Math.tan(rad);
            }
            if ("ln".equals(fn)) { if (a <= 0) throw new EvalException("Domain error"); return Math.log(a); }
            if ("log".equals(fn)) { if (a <= 0) throw new EvalException("Domain error"); return Math.log10(a); }
            if ("sqrt".equals(fn)) { if (a < 0) throw new EvalException("Invalid root"); return Math.sqrt(a); }
            throw new EvalException("Unknown func");
        }
        throw new EvalException("Syntax error");
    }
}
