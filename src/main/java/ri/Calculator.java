package ri;

/** Bounded arithmetic for RI-01 installations without a compatible HBM calculator. */
final class Calculator {
    private final String input;
    private int index;

    private Calculator(String input) {
        this.input = input.replaceAll("\\s+", "");
    }

    static double evaluate(String input) {
        if (input.length() > 256) throw new IllegalArgumentException();
        Calculator parser = new Calculator(input);
        double value = parser.expression();
        if (parser.index != parser.input.length() || !Double.isFinite(value)) {
            throw new IllegalArgumentException();
        }
        return value;
    }

    private boolean take(char expected) {
        if (index >= input.length() || input.charAt(index) != expected) return false;
        index++;
        return true;
    }

    private double expression() {
        double value = term();
        while (true) {
            if (take('+')) value += term();
            else if (take('-')) value -= term();
            else return value;
        }
    }

    private double term() {
        double value = unary();
        while (true) {
            if (take('*')) value *= unary();
            else if (take('/')) value /= unary();
            else if (take('%')) value %= unary();
            else return value;
        }
    }

    private double unary() {
        if (take('+')) return unary();
        if (take('-')) return -unary();
        double base = atom();
        return take('^') ? Math.pow(base, unary()) : base;
    }

    private double atom() {
        if (take('(')) {
            double value = expression();
            if (!take(')')) throw new IllegalArgumentException();
            return value;
        }
        int start = index;
        while (index < input.length() && "0123456789.".indexOf(input.charAt(index)) >= 0) index++;
        return Double.parseDouble(input.substring(start, index));
    }
}
