package pers.roinflam.structworkshop.data;

public final class EntryFormatException extends Exception {
    private final int line;

    public EntryFormatException(String msg, int line) {
        super(msg);
        this.line = line;
    }

    public int line() {
        return line;
    }
}
