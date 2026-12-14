package pers.roinflam.structworkshop.data;

import pers.roinflam.structworkshop.core.Perm;

// 序号直接上网络，只往末尾加
public enum NativeAction {
    RESET, RESET_ALL, DELETE_ORPHAN, SET_ENABLED, ADOPT_TEMPLATE, APPLY_TEMPLATE, REVERT_TEMPLATE,
    GENERATE_SAMPLE, SET_REPLACED_BY, LOCATE;

    public boolean content() {
        return switch (this) {
            case ADOPT_TEMPLATE, APPLY_TEMPLATE, REVERT_TEMPLATE, GENERATE_SAMPLE, SET_REPLACED_BY -> true;
            default -> false;
        };
    }

    public Perm required() {
        return switch (this) {
            case RESET_ALL -> Perm.ADMIN;
            case GENERATE_SAMPLE -> Perm.PLACE;
            case LOCATE -> Perm.VIEW;
            default -> Perm.EDIT;
        };
    }
}
