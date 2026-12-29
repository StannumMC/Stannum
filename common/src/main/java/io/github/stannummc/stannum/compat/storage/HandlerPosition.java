package io.github.stannummc.stannum.compat.storage;

/** One-based; zero means this selector has no verified origin. */
public interface HandlerPosition {
    int stannum$handlerPosition();
    void stannum$handlerPosition(int position);
}
