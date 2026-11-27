package pers.roinflam.structworkshop.client.ui.theme;

/**
 * 字的语气。主题按「语气 + 底」给出颜色和阴影（{@link UiSkin#text}）。
 * {@link #SELECTED_DISABLED} 是「禁用但选中」，主题没单独给时退回 {@link #DISABLED}。
 * 危险字分三种：{@link #DANGER} 醒目的红，{@link #DANGER_SOFT} 柔和一档的红（菜单里的危险项、排除项、出错提示），
 * {@link #ON_DANGER} 实心危险底上的字；主题没单独给后两种时都按 DANGER 取。
 */
public enum Tone {
    PRIMARY, SECONDARY, HINT, DISABLED, TITLE, LINK, LINK_HOVER, LINK_PRESSED,
    ACCENT, ON_ACCENT, SELECTED, SELECTED_DISABLED, DANGER, DANGER_SOFT, ON_DANGER, WARNING, SUCCESS, VALUE
}
