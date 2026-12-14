package pers.roinflam.structworkshop.client.ui.theme;

public record Motion(boolean animate, int fast, int base, int slow, int page, int caretBlinkMs,
                     boolean smoothScroll, ToastMotion toast) {
    public enum ToastMotion {
        FADE_SLIDE,
        NONE,
        SLIDE_RIGHT
    }
}
