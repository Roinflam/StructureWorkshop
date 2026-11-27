package pers.roinflam.structworkshop.data;

import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/** 试放 / 撤销的结果。checks 最多 64 行。 */
public record PlaceOutcome(PlaceStatus status, List<CheckLine> checks, @Nullable BoundingBox box, boolean undoable) {
    public static final int MAX_CHECKS = 64;

    public void write(FriendlyByteBuf buf) {
        buf.writeEnum(status);
        Wire.writeList(buf, checks, MAX_CHECKS, (b, c) -> c.write(b));
        buf.writeNullable(box, Wire::writeBox);
        buf.writeBoolean(undoable);
    }

    public static PlaceOutcome read(FriendlyByteBuf buf) {
        PlaceStatus status = Wire.readEnum(buf, PlaceStatus.class);
        List<CheckLine> checks = Wire.readList(buf, MAX_CHECKS, CheckLine::read);
        BoundingBox box = buf.readNullable(Wire::readBox);
        return new PlaceOutcome(status, checks, box, buf.readBoolean());
    }
}
