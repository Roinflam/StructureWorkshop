package pers.roinflam.structworkshop.client.ui.screen;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.List;
import java.util.function.UnaryOperator;
import javax.annotation.Nullable;
import pers.roinflam.structworkshop.data.EntrySummary;
import pers.roinflam.structworkshop.data.FieldError;
import pers.roinflam.structworkshop.data.StructureEntry;

interface EditHost {
    @Nullable
    StructureEntry working();

    JsonObject tree();

    JsonObject defaultTree();

    @Nullable
    EntrySummary summary();

    boolean canEdit();

    boolean pro();

    void edit(UnaryOperator<StructureEntry> fn);

    void set(String path, JsonElement value);

    List<FieldError> errorsFor(String path);

    StructureLibraryScreen screen();

    void switchToPro(int proTab);

    void highlightGround(boolean on);
}
