package io.github.stannummc.stannum.compat.storage;

import java.util.List;

public final class CellChain {
    private CellChain() {}

    public static boolean nativeVariants(List<?> chain, Class<?> owner, Class<?> variant) {
        if (chain.getClass() != owner) return false;
        for (int i = 0; i < chain.size(); i++) {
            Object value = chain.get(i);
            if (value == null || value.getClass() != variant) return false;
        }
        return true;
    }
}
