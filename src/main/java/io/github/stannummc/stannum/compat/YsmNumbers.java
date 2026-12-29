package io.github.stannummc.stannum.compat;

/** Both bridges are installed only on final, unmodified evaluator and literal classes. */
public final class YsmNumbers {
    public interface Evaluator {
        void stannum$clearExpressionState();
    }

    public interface Literal {
        float stannum$literal();
    }

    private YsmNumbers() {}

    public static float evaluate(Object evaluator, Object literal) {
        float number;
        try {
            number = ((Literal) literal).stannum$literal();
        } finally {
            ((Evaluator) evaluator).stannum$clearExpressionState();
        }
        return Float.isNaN(number) ? 0.0f : number;
    }
}
