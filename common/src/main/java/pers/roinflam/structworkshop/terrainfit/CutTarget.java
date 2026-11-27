package pers.roinflam.structworkshop.terrainfit;

/** 一列削高最低能削到哪（top，不取整）；base 是定下它的那个 piece 的地面层。 */
public record CutTarget(double top, int base) {
    public int floorY() {
        return (int) Math.ceil(top - 1e-7);
    }
}
