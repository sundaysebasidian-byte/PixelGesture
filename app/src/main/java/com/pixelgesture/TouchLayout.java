package com.pixelgesture;

/** Physical (not RTL-relative) rectangles in full display coordinates, excluding reserved system UI. */
final class TouchLayout {
    private TouchLayout() {}
    static int px(float density, int dp) { return Math.round(density * dp); }

    static final class Box {
        final int x, y, w, h;
        Box(int x, int y, int w, int h) { this.x=x; this.y=y; this.w=w; this.h=h; }
    }

    static Box[] plan(int screenW, int screenH, int left, int top, int right, int bottom,
                      float density, int widthDp, int enabled) {
        Box[] result = new Box[5];
        int w = screenW - left - right, h = screenH - top - bottom;
        if (w <= 0 || h <= 0) return result;
        int edge = Math.min(px(density, Math.max(12, Math.min(40, widthDp))), Math.min(h, w));
        int end = top + h;
        // The navigation bar (if present) is already outside [top,end).
        int bottomEnd = Math.min(end, screenH - px(density, 8));
        if (has(enabled, TouchGesture.BOTTOM) && bottomEnd > top) {
            int zoneH = Math.min(edge, bottomEnd - top);
            result[TouchGesture.BOTTOM] = new Box(left, bottomEnd - zoneH, w, zoneH);
            end = bottomEnd - zoneH;
        }
        int cornerY = top + px(density, 4);
        int cornerH = Math.min(edge, Math.max(0, end - cornerY));
        int cornerW = Math.min(px(density, 88), w);
        if (has(enabled, TouchGesture.TOP_LEFT) && has(enabled, TouchGesture.TOP_RIGHT))
            cornerW = Math.min(cornerW, w / 2);
        int sideW = edge;
        if (has(enabled, TouchGesture.LEFT) && has(enabled, TouchGesture.RIGHT))
            sideW = Math.min(sideW, w / 2);
        for (int side = TouchGesture.LEFT; side <= TouchGesture.RIGHT; side++) {
            int corner = side == TouchGesture.LEFT ? TouchGesture.TOP_LEFT : TouchGesture.TOP_RIGHT;
            if (has(enabled, corner) && cornerH > 0 && cornerW > 0) {
                result[corner] = new Box(side == TouchGesture.LEFT ? left : left+w-cornerW,
                        cornerY, cornerW, cornerH);
            }
        }
        for (int side = TouchGesture.LEFT; side <= TouchGesture.RIGHT; side++) {
            int x = side == TouchGesture.LEFT ? left : left+w-sideW;
            int start = top + px(density, 12);
            for (int c = TouchGesture.TOP_LEFT; c <= TouchGesture.TOP_RIGHT; c++) {
                Box corner = result[c];
                if (corner != null && corner.x < x+sideW && x < corner.x+corner.w)
                    start = Math.max(start, corner.y+corner.h);
            }
            int stop = Math.min(end, top + h - px(density, 12));
            if (has(enabled, side) && sideW > 0 && stop > start)
                result[side] = new Box(x, start, sideW, stop - start);
        }
        return result;
    }

    private static boolean has(int mask, int bit) { return (mask & (1 << bit)) != 0; }
}
