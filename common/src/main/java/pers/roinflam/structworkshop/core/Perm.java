package pers.roinflam.structworkshop.core;

public enum Perm {
    VIEW, EDIT, PLACE, ADMIN;

    public int bit() {
        return 1 << ordinal();
    }
}
