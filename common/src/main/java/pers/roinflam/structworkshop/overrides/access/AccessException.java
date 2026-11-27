package pers.roinflam.structworkshop.overrides.access;

public final class AccessException extends RuntimeException {
    private final String item;

    public AccessException(String item, String message) {
        super(item + ": " + message);
        this.item = item;
    }

    public AccessException(String item, Throwable cause) {
        super(item + ": " + cause, cause);
        this.item = item;
    }

    public String item() {
        return item;
    }
}
