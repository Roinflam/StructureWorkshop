package pers.roinflam.structworkshop.client.ui.theme;

/**
 * 部件的样式，只管用途、不管大小：小号按钮就是高度比 {@link Metrics#buttonH()} 矮，主题按传进来的 h 选大小，
 * 所以「小号危险按钮」= DANGER + 小的 h。{@link #LINK} 是没有底、只有字和下划线的「可点文字」
 * （图册把小按钮都画成它），别的主题收到 LINK 按 {@link #DEFAULT} 画。
 *
 * <p>INFO / WARNING / SUCCESS 只给提示框（{@link Part#NOTICE}）用，提示框的危险态用 DANGER。
 */
public enum Variant { DEFAULT, PRIMARY, SECONDARY, GHOST, DANGER, DANGER_GHOST, LINK, INFO, WARNING, SUCCESS }
