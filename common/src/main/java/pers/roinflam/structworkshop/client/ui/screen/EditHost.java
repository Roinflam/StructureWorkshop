package pers.roinflam.structworkshop.client.ui.screen;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.List;
import java.util.function.UnaryOperator;
import javax.annotation.Nullable;
import pers.roinflam.structworkshop.data.EntrySummary;
import pers.roinflam.structworkshop.data.FieldError;
import pers.roinflam.structworkshop.data.StructureEntry;

/**
 * 标签页拿来读写当前结构的接口（详情面板实现）：读草稿、按路径或整体改、查字段的校验问题、切页。
 */
interface EditHost {
    /** 当前的工作副本（草稿）；详情还没到时为 null。 */
    @Nullable
    StructureEntry working();

    /** 工作副本的 JSON 树（缓存，改动后重建），按路径取值用。 */
    JsonObject tree();

    /** 默认值的 JSON 树（按当前「放在」推出的默认），「↺ 恢复默认」和脚注用。 */
    JsonObject defaultTree();

    @Nullable
    EntrySummary summary();

    boolean canEdit();

    boolean pro();

    void edit(UnaryOperator<StructureEntry> fn);

    void set(String path, JsonElement value);

    /** 这个字段的校验问题（本地实时 + 服务端退回的）。 */
    List<FieldError> errorsFor(String path);

    StructureLibraryScreen screen();

    void switchToPro(int proTab);

    /** 调「嵌入地下 / 垂直偏移」时预览里的地面线高亮。 */
    void highlightGround(boolean on);
}
