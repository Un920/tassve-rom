package com.tassve.calculator;

import java.util.Locale;

/**
 * Pure Java recursive-descent expression parser for TassVECalculator (Pixel 9.1 parity).
 * Supports +, -, *, /, ^ (right-associative), postfix ! and ^2, Google-style %
 * (a+b% = a + a*(b/100), a-b% = a - a*(b/100), standalone b% = b/100),
 * parentheses, implicit multiplication, unary +/-, constants pi/e,
 * and trig/inverse-trig/log/ln/sqrt/exp/10^x in DEG or RAD mode.
 */
final class ExprParser {
    static final class EvalException extends Exception {
        EvalException(String msg) { super(msg); }
    }

    private final String mInput;
    private final boolean mDegree;
    private int mPos;

    private ExprParser(String input, boolean degree) {
        mInput = input;
        mDegree = degree;
    }

    static double evaluate(String raw, boolean autoCloseParens, boolean degreeMode) throws EvalException {
        if (raw == null) throw new EvalException("Format error");
        String s = raw.replace('\u00d7', '*')
                .replace('\u00f7', '/')
                .replace('\u2212', '-')
                .replace('\u03c0', 'p')
                .replace('\u221a', 'r')
                .replace("\u00b2", "^2")
                .replace("sin\u207b\u00b9", "asin")
                .replace("cos\u207b\u00b9", "acos")
                .replace("tan\u207b\u00b9", "atan")
                .replace(",", "")
                .trim();
        if (s.length() == 0) throw new EvalException("Format error");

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

        ExprParser p = new ExprParser(s, degreeMode);
        double val = p.parseExpr();
        p.skipSpaces();
        if (p.mPos < p.mInput.length()) throw new EvalException("Format error");
        if (Double.isNaN(val) || Double.isInfinite(val)) throw new EvalException("Undefined");
        return val;
    }

    static String format(double v) {
        if (Double.isNaN(v) || Double.isInfinite(v)) return "Undefined";
        if (Math.abs(v) < 1e-12) return "0";
        double ri = Math.rint(v);
        if (Math.abs(v) < 1e14 && Math.abs(v - ri) < 1e-11 * Math.max(1.0, Math.abs(v))) {
            return groupNumber(Long.toString((long) ri));
        }
        String s = String.format(Locale.US, "%.10g", v);
        if (s.indexOf('e') < 0 && s.indexOf('E') < 0 && s.indexOf('.') >= 0) {
            int end = s.length();
            while (end > 0 && s.charAt(end - 1) == '0') end--;
            if (end > 0 && s.charAt(end - 1) == '.') end--;
            s = s.substring(0, end);
        } else {
            int eIdx = s.indexOf('e');
            if (eIdx < 0) eIdx = s.indexOf('E');
            if (eIdx > 0) {
                String mant = s.substring(0, eIdx);
                String exp = s.substring(eIdx).replace('e', 'E');
                if (mant.indexOf('.') >= 0) {
                    int end = mant.length();
                    while (end > 0 && mant.charAt(end - 1) == '0') end--;
                    if (end > 0 && mant.charAt(end - 1) == '.') end--;
                    mant = mant.substring(0, end);
                }
                s = mant + exp;
            }
        }
        if ("-0".equals(s)) return "0";
        return groupNumber(s);
    }

    static String groupNumber(String s) {
        if (s == null || s.length() == 0) return "";
        int start = (s.charAt(0) == '-' || s.charAt(0) == '\u2212') ? 1 : 0;
        int end = s.length();
        for (int i = start; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '.' || c == 'E' || c == 'e') {
                end = i;
                break;
            }
            if (c < '0' || c > '9') return s;
        }
        if (end - start <= 3) return s;
        StringBuilder out = new StringBuilder(s.length() + 6);
        out.append(s, 0, start);
        int digits = end - start;
        for (int i = 0; i < digits; i++) {
            if (i > 0 && (digits - i) % 3 == 0) out.append(',');
            out.append(s.charAt(start + i));
        }
        out.append(s, end, s.length());
        return out.toString();
    }

    /** Formats an expression string by inserting thousands commas in integer parts only. */
    static String formatGrouped(String raw) {
        if (raw == null || raw.length() == 0) return "";
        StringBuilder out = new StringBuilder(raw.length() + 8);
        int i = 0;
        int n = raw.length();
        while (i < n) {
            char c = raw.charAt(i);
            if (c >= '0' && c <= '9') {
                int j = i;
                while (j < n && raw.charAt(j) >= '0' && raw.charAt(j) <= '9') j++;
                boolean afterDot = i > 0 && raw.charAt(i - 1) == '.';
                boolean afterExp = i > 0 && (raw.charAt(i - 1) == 'E' || raw.charAt(i - 1) == 'e')
                        || (i > 1 && (raw.charAt(i - 2) == 'E' || raw.charAt(i - 2) == 'e')
                        && (raw.charAt(i - 1) == '-' || raw.charAt(i - 1) == '\u2212' || raw.charAt(i - 1) == '+'));
                if (!afterDot && !afterExp && j - i > 3) {
                    int digits = j - i;
                    for (int k = 0; k < digits; k++) {
                        if (k > 0 && (digits - k) % 3 == 0) out.append(',');
                        out.append(raw.charAt(i + k));
                    }
                } else {
                    out.append(raw, i, j);
                }
                i = j;
            } else {
                out.append(c);
                i++;
            }
        }
        return out.toString();
    }

    private void skipSpaces() {
        while (mPos < mInput.length() && mInput.charAt(mPos) == ' ') mPos++;
    }

    private boolean match(char c) {
        skipSpaces();
        if (mPos < mInput.length() && mInput.charAt(mPos) == c) {
            mPos++;
            return true;
        }
        return false;
    }

    private char peek() {
        skipSpaces();
        return mPos < mInput.length() ? mInput.charAt(mPos) : '\0';
    }

    private double parseExpr() throws EvalException {
        double v = parseTerm();
        while (true) {
            if (match('+')) {
                double rhs = parseTermRaw();
                if (match('%')) {
                    rhs = v * (rhs / 100.0);
                    while (true) {
                        if (match('%')) rhs /= 100.0;
                        else if (match('!')) rhs = factorial(rhs);
                        else break;
                    }
                }
                v += rhs;
            } else if (match('-')) {
                double rhs = parseTermRaw();
                if (match('%')) {
                    rhs = v * (rhs / 100.0);
                    while (true) {
                        if (match('%')) rhs /= 100.0;
                        else if (match('!')) rhs = factorial(rhs);
                        else break;
                    }
                }
                v -= rhs;
            } else {
                break;
            }
        }
        return v;
    }

    private double parseTermRaw() throws EvalException {
        int saved = mPos;
        double u = parseUnaryNoPct();
        if (peek() == '%') {
            // Let caller handle a + b% / a - b% semantics if this term is a simple b%
            return u;
        }
        mPos = saved;
        return parseTerm();
    }

    private double parseUnaryNoPct() throws EvalException {
        if (match('+')) return parseUnaryNoPct();
        if (match('-')) return -parseUnaryNoPct();
        double base = parsePrimary();
        if (match('^')) {
            double res = Math.pow(base, parseUnary());
            if (Double.isNaN(res) || Double.isInfinite(res)) throw new EvalException("Undefined");
            return res;
        }
        return base;
    }

    private double parseTerm() throws EvalException {
        double v = parseUnary();
        while (true) {
            if (match('*')) {
                v *= parseUnary();
            } else if (match('/')) {
                double d = parseUnary();
                if (d == 0.0) throw new EvalException("Can't divide by 0");
                v /= d;
            } else {
                char c = peek();
                if (c == '(' || c == 'p' || c == 'e' || c == 'r' || (c >= 'a' && c <= 'z')) {
                    v *= parseUnary();
                } else {
                    break;
                }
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
            if (Double.isNaN(res) || Double.isInfinite(res)) throw new EvalException("Undefined");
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
        if (x < 0 || x > 170 || Math.abs(x - Math.rint(x)) > 1e-9) throw new EvalException("Undefined");
        int n = (int) Math.rint(x);
        double r = 1.0;
        for (int i = 2; i <= n; i++) r *= i;
        return r;
    }

    private double parsePrimary() throws EvalException {
        skipSpaces();
        if (mPos >= mInput.length()) throw new EvalException("Format error");
        char c = mInput.charAt(mPos);
        if (c == '(') {
            mPos++;
            double v = parseExpr();
            if (!match(')')) throw new EvalException("Format error");
            return v;
        }
        if (c == 'p') {
            mPos++;
            return Math.PI;
        }
        if (c == 'e' && (mPos + 1 >= mInput.length() || !Character.isLetter(mInput.charAt(mPos + 1)))) {
            mPos++;
            return Math.E;
        }
        if (c == 'r') {
            mPos++;
            double a = parseUnary();
            if (a < 0) throw new EvalException("Undefined");
            return Math.sqrt(a);
        }
        if ((c >= '0' && c <= '9') || c == '.') {
            int st = mPos;
            boolean dot = false;
            while (mPos < mInput.length()) {
                char ch = mInput.charAt(mPos);
                if (ch >= '0' && ch <= '9') mPos++;
                else if (ch == '.' && !dot) { dot = true; mPos++; }
                else break;
            }
            // Handle scientific notation from previous result (e.g. 1.5E10)
            if (mPos < mInput.length() && (mInput.charAt(mPos) == 'E' || mInput.charAt(mPos) == 'e')) {
                int saved = mPos;
                mPos++;
                if (mPos < mInput.length() && (mInput.charAt(mPos) == '+' || mInput.charAt(mPos) == '-')) mPos++;
                int expStart = mPos;
                while (mPos < mInput.length() && Character.isDigit(mInput.charAt(mPos))) mPos++;
                if (mPos == expStart) mPos = saved;
            }
            String num = mInput.substring(st, mPos);
            if (".".equals(num)) throw new EvalException("Format error");
            try {
                return Double.parseDouble(num);
            } catch (NumberFormatException nfe) {
                throw new EvalException("Format error");
            }
        }
        if (c >= 'a' && c <= 'z') {
            int st = mPos;
            while (mPos < mInput.length() && Character.isLetter(mInput.charAt(mPos))) mPos++;
            String fn = mInput.substring(st, mPos);
            double a = parseUnary();
            if ("sin".equals(fn)) {
                double rad = mDegree ? Math.toRadians(a) : a;
                double v = Math.sin(rad);
                return Math.abs(v) < 1e-12 ? 0.0 : v;
            }
            if ("cos".equals(fn)) {
                double rad = mDegree ? Math.toRadians(a) : a;
                double v = Math.cos(rad);
                return Math.abs(v) < 1e-12 ? 0.0 : v;
            }
            if ("tan".equals(fn)) {
                double rad = mDegree ? Math.toRadians(a) : a;
                if (Math.abs(Math.cos(rad)) < 1e-12) throw new EvalException("Undefined");
                double v = Math.tan(rad);
                return Math.abs(v) < 1e-12 ? 0.0 : v;
            }
            if ("asin".equals(fn)) {
                if (a < -1.0 || a > 1.0) throw new EvalException("Undefined");
                double r = Math.asin(a);
                return mDegree ? Math.toDegrees(r) : r;
            }
            if ("acos".equals(fn)) {
                if (a < -1.0 || a > 1.0) throw new EvalException("Undefined");
                double r = Math.acos(a);
                return mDegree ? Math.toDegrees(r) : r;
            }
            if ("atan".equals(fn)) {
                double r = Math.atan(a);
                return mDegree ? Math.toDegrees(r) : r;
            }
            if ("ln".equals(fn)) {
                if (a <= 0) throw new EvalException("Undefined");
                return Math.log(a);
            }
            if ("log".equals(fn)) {
                if (a <= 0) throw new EvalException("Undefined");
                return Math.log10(a);
            }
            if ("sqrt".equals(fn)) {
                if (a < 0) throw new EvalException("Undefined");
                return Math.sqrt(a);
            }
            throw new EvalException("Format error");
        }
        throw new EvalException("Format error");
    }
}
