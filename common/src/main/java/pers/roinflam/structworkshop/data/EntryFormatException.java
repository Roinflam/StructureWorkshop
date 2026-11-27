package pers.roinflam.structworkshop.data;

/** 参数文件 / 补丁读不出来。line 是出错的行号（1 起算），不知道行号时为 0。 */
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
