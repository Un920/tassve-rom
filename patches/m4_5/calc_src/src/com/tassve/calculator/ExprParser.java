package com.tassve.calculator;

/**
 * Pure Java recursive-descent expression parser for TassVECalculator.
 * Supports +, -, *, /, %, ^ (right-associative), parentheses, implicit
 * multiplication (2(3), 3pi, 2sqrt(9)), unary +/-, constants pi/e, and
 * trig/log/sqrt functions (degree mode for sin/cos/tan).
 */
final class ExprParser {
    static final class EvalException extends Exception {
        EvalException(String msg) {
            super(msg);
        }
    }

    private final String mInput;
    private int mPos;

    private ExprParser(String input) {
        mInput = input;
        mPos = 0;
    }

    static double evaluate(String raw, boolean autoCloseParens) throws EvalException {
        if (raw == null) throw new EvalException("Empty");
        String s = normalize(raw);
        if (s.length() == 0) throw new EvalException("Empty");

        if (autoCloseParens) {
            int open = 0;
            for (int i = 0; i < s.length(); i++) {
                char c = s.charAt(i);
                if (c == '(') open++;
                else if (c == ')' && open > 0) open--;
            }
            StringBuilder sb = new StringBuilder(s);
            while (open > 0) {
                sb.append(')');
                open--;
            }
            s = sb.toString();
        }

        ExprParser p = new ExprParser(s);
        double val = p.parseExpr();
        p.skipSpaces();
        if (p.mPos < p.mInput.length()) {
            throw new EvalException("Syntax error");
        }
        if (Double.isNaN(val) || Double.isInfinite(val)) {
            throw new EvalException("Math error");
        }
        return val;
    }

    static String format(double v) {
        if (Double.isNaN(v) || Double.isInfinite(v)) return "Error";
        if (Math.abs(v) < 1e-12) return "0";
        // Eliminate IEEE 754 noise like 0.30000000000000004
        double roundedInt = Math.rint(v);
        if (Math.abs(v) < 1e14 && Math.abs(v - roundedInt) < 1e-11 * Math.max(1.0, Math.abs(v))) {
            return Long.toString((long) roundedInt);
        }
        String s = String.format(java.util.Locale.US, "%.10g", v);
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
                String exp = s.substring(eIdx);
                if (mant.indexOf('.') >= 0) {
                    int end = mant.length();
                    while (end > 0 && mant.charAt(end - 1) == '0') end--;
                    if (end > 0 && mant.charAt(end - 1) == '.') end--;
                    mant = mant.substring(0, end);
                }
                s = mant + exp;
            }
        }
        return s.equals("-0") ? "0" : s;
    }

    private static String normalize(String raw) {
        String s = raw.replace('\u00d7', '*')
                .replace('\u00f7', '/')
                .replace('\u2212', '-')
                .replace('\u03c0', 'p')
                .replace('\u221a', 'r')
                .replace(",", "")
                .trim();
        return s;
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

    // expr := term (('+' | '-') term)*
    private double parseExpr() throws EvalException {
        double v = parseTerm();
        while (true) {
            if (match('+')) {
                v += parseTerm();
            } else if (match('-')) {
                v -= parseTerm();
            } else {
                break;
            }
        }
        return v;
    }

    // term := unary (('*' | '/' | implicit-mul) unary)*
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

    // unary := ('+' | '-') unary | power
    private double parseUnary() throws EvalException {
        if (match('+')) return parseUnary();
        if (match('-')) return -parseUnary();
        return parsePower();
    }

    // power := postfix ('^' unary)?
    private double parsePower() throws EvalException {
        double base = parsePostfix();
        if (match('^')) {
            double exp = parseUnary();
            double res = Math.pow(base, exp);
            if (Double.isNaN(res) || Double.isInfinite(res)) {
                throw new EvalException("Math error");
            }
            return res;
        }
        return base;
    }

    // postfix := primary ('%')*
    private double parsePostfix() throws EvalException {
        double v = parsePrimary();
        while (match('%')) {
            v /= 100.0;
        }
        return v;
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
            double arg = parseUnary();
            if (arg < 0) throw new EvalException("Invalid root");
            return Math.sqrt(arg);
        }
        if ((c >= '0' && c <= '9') || c == '.') {
            int start = mPos;
            boolean dot = false;
            while (mPos < mInput.length()) {
                char ch = mInput.charAt(mPos);
                if (ch >= '0' && ch <= '9') {
                    mPos++;
                } else if (ch == '.' && !dot) {
                    dot = true;
                    mPos++;
                } else {
                    break;
                }
            }
            String num = mInput.substring(start, mPos);
            if (num.equals(".")) throw new EvalException("Invalid number");
            try {
                return Double.parseDouble(num);
            } catch (NumberFormatException ex) {
                throw new EvalException("Invalid number");
            }
        }
        if (c >= 'a' && c <= 'z') {
            int start = mPos;
            while (mPos < mInput.length() && Character.isLetter(mInput.charAt(mPos))) mPos++;
            String fn = mInput.substring(start, mPos);
            double arg = parseUnary();
            if ("sin".equals(fn)) return Math.sin(Math.toRadians(arg));
            if ("cos".equals(fn)) return Math.cos(Math.toRadians(arg));
            if ("tan".equals(fn)) {
                double rad = Math.toRadians(arg);
                if (Math.abs(Math.cos(rad)) < 1e-12) throw new EvalException("Undefined");
                return Math.tan(rad);
            }
            if ("ln".equals(fn)) {
                if (arg <= 0) throw new EvalException("Domain error");
                return Math.log(arg);
            }
            if ("log".equals(fn)) {
                if (arg <= 0) throw new EvalException("Domain error");
                return Math.log10(arg);
            }
            if ("sqrt".equals(fn)) {
                if (arg < 0) throw new EvalException("Invalid root");
                return Math.sqrt(arg);
            }
            throw new EvalException("Unknown func");
        }
        throw new EvalException("Syntax error");
    }
}
