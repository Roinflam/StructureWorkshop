package pers.roinflam.structworkshop.core;

/** 四种权限：看、改、试放、管理。客户端权限位按 {@link #bit()} 打包。 */
public enum Perm {
    VIEW, EDIT, PLACE, ADMIN;

    public int bit() {
        return 1 << ordinal();
    }
}
