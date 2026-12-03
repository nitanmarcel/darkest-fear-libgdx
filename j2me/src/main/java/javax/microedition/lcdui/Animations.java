package javax.microedition.lcdui;

import com.badlogic.gdx.Gdx;
import darkestfear.menu.LightBridge;

final class Animations {

    private static final int PLAYER = 0, ENEMY = 1, CREATURE = 2, BOSS = 3, ACTORS = 4;
    private static final float GHOST_TIME = 250f;
    private static final int SHADOW = 98;
    private static final float STRIDE_FROM = 0.1f, STRIDE_TO = 0.7f;
    private static final float PAUSE_FRAMES = 1.5f, BEHIND = 0.75f, CATCH_UP = 0.2f, FASTEST = 1.5f, TOO_FAR = 4f;
    private static final int NEAR = 12;
    private static final float SWING_PULL = 200f, SWING_DRAG = 14f, SWING_REACH = 1.5f;

    static int x, y, clipX, clipY, clipW, clipH;
    static float dx, dy;

    private static long synced = -1;
    private static int[] camera;
    private static final int[][] motion = new int[ACTORS][];
    private static final boolean[] known = new boolean[ACTORS];
    private static final float[] shownX = new float[ACTORS], shownY = new float[ACTORS];
    private static final float[] offX = new float[ACTORS], offY = new float[ACTORS];
    private static final int[] pose = new int[ACTORS];
    private static float slideX, slideY;
    private static float swingX, swingY, swingSpeedX, swingSpeedY, speedX, speedY;
    private static boolean inPlayer;
    private static int shownLevel = -1;
    private static final long[] ghostSeen = new long[ACTORS], ghostFrom = new long[ACTORS];
    private static final Image[] ghostImage = new Image[ACTORS];
    private static final short[][] ghostSprite = new short[ACTORS][];
    private static final float[] ghostX = new float[ACTORS], ghostY = new float[ACTORS];

    private Animations() {
    }

    private static void sync() {
        long now = Gdx.graphics.getFrameId();
        if (now == synced) {
            return;
        }
        synced = now;
        inPlayer = false;
        slideX = slideY = 0f;
        camera = Graphics.smoothEnabled ? LightBridge.camera() : null;
        for (int who = 0; who < ACTORS; who++) {
            motion[who] = camera == null ? null : LightBridge.actorMotion(who);
            offX[who] = offY[who] = 0f;
            if (motion[who] == null) {
                known[who] = false;
            } else if (who == PLAYER) {
                boolean moving = known[who];
                float fromX = shownX[who], fromY = shownY[who];
                follow(who, motion[who]);
                swing(moving, shownX[who] - fromX, shownY[who] - fromY);
            } else {
                follow(who, motion[who]);
            }
        }
        if (motion[PLAYER] == null) {
            swing(false, 0f, 0f);
        }
        int level = camera == null ? -1 : LightBridge.levelIndex();
        if (level != shownLevel) {
            java.util.Arrays.fill(ghostImage, null);
        }
        shownLevel = level;
        if (motion[PLAYER] != null) {
            int[] c = camera;
            int scale = Graphics.RENDER_SCALE;
            float px = shownX[PLAYER], py = shownY[PLAYER];
            float camX = px <= c[2] ? c[2] : px >= c[3] ? c[3] : px;
            float camY = py <= c[4] ? c[4] : py >= c[5] ? c[5] : py;
            slideX = Math.round((camX - c[0]) * scale) / (float) scale;
            slideY = Math.round((camY - c[1]) * scale) / (float) scale;
        }
    }

    private static void follow(int who, int[] m) {
        float tx = m[0], ty = m[1];
        if (m[3] != 0 && m[4] > 0) {
            float t = m[3] * (float) Graphics.TILE / m[4];
            tx = m[5] * Graphics.TILE + (m[2] == 1 ? t : m[2] == 3 ? -t : 0f);
            ty = m[6] * Graphics.TILE + (m[2] == 2 ? t : m[2] == 4 ? -t : 0f);
        }
        float gapX = tx - shownX[who], gapY = ty - shownY[who];
        float gap = (float) Math.sqrt(gapX * gapX + gapY * gapY);
        float ms = Math.min(0.05f, Gdx.graphics.getDeltaTime()) * 1000f;
        float step = m[4] <= 0 ? TOO_FAR : Graphics.TILE * ms / m[4]
                * Math.min(FASTEST, m[4] / (m[4] + PAUSE_FRAMES * ms) + CATCH_UP * Math.max(0f, gap - BEHIND));
        if (!known[who] || gap > TOO_FAR || gap <= step) {
            shownX[who] = tx;
            shownY[who] = ty;
        } else {
            shownX[who] += gapX / gap * step;
            shownY[who] += gapY / gap * step;
        }
        known[who] = true;
        float along = (m[2] == 1 || m[2] == 3 ? shownX[who] : shownY[who]) / Graphics.TILE;
        int tile = (int) Math.floor(along);
        float part = m[2] == 1 || m[2] == 2 ? along - tile : tile + 1 - along;
        pose[who] = who == ENEMY ? (part >= 0.5f && part < 1f ? 1 : 0)
                : part >= STRIDE_FROM && part < STRIDE_TO ? (tile & 1) * 2 : 1;
        int scale = Graphics.RENDER_SCALE;
        offX[who] = Math.round((shownX[who] - m[0]) * scale) / (float) scale;
        offY[who] = Math.round((shownY[who] - m[1]) * scale) / (float) scale;
    }

    private static void swing(boolean moving, float movedX, float movedY) {
        float dt = Math.min(0.05f, Gdx.graphics.getDeltaTime());
        if (!moving || dt <= 0f || Math.abs(movedX) + Math.abs(movedY) > TOO_FAR) {
            swingX = swingY = swingSpeedX = swingSpeedY = speedX = speedY = 0f;
            return;
        }
        float nowX = movedX / dt, nowY = movedY / dt;
        swingSpeedX += -(SWING_PULL * swingX + SWING_DRAG * swingSpeedX) * dt - (nowX - speedX);
        swingSpeedY += -(SWING_PULL * swingY + SWING_DRAG * swingSpeedY) * dt - (nowY - speedY);
        swingX = Math.max(-SWING_REACH, Math.min(SWING_REACH, swingX + swingSpeedX * dt));
        swingY = Math.max(-SWING_REACH, Math.min(SWING_REACH, swingY + swingSpeedY * dt));
        speedX = nowX;
        speedY = nowY;
    }

    private static float snapped(float value) {
        return Math.round(value * Graphics.RENDER_SCALE) / (float) Graphics.RENDER_SCALE;
    }

    static void ghosts() {
        sync();
        long frame = Gdx.graphics.getFrameId(), now = System.currentTimeMillis();
        for (int i = CREATURE; i <= BOSS; i++) {
            if (ghostImage[i] == null || ghostSeen[i] == frame) {
                ghostFrom[i] = 0;
                continue;
            }
            if (camera == null || (ghostFrom[i] == 0 && LightBridge.peek("l", boolean.class) == 0)) {
                ghostImage[i] = null;
                continue;
            }
            if (ghostFrom[i] == 0) {
                ghostFrom[i] = now;
            }
            float left = 1f - (now - ghostFrom[i]) / GHOST_TIME;
            if (left <= 0f) {
                ghostImage[i] = null;
                continue;
            }
            short[] a = ghostSprite[i];
            SceneCompositor.drawGhost(ghostImage[i], a, snapped(ghostX[i] - camera[0]) + Graphics.VIRTUAL_WIDTH / 2 - a[4],
                    snapped(ghostY[i] - camera[1]) + Graphics.playAreaH / 2 - a[5], Math.round(255 * left));
        }
    }

    static float slideX() {
        sync();
        return slideX;
    }

    static float slideY() {
        sync();
        return slideY;
    }

    static float lightX() {
        sync();
        return offX[PLAYER] + swingX;
    }

    static float lightY() {
        sync();
        return offY[PLAYER] + swingY;
    }

    private static int owner(int id, int ax, int ay) {
        int halfW = Graphics.VIRTUAL_WIDTH / 2 - camera[0], halfH = Graphics.playAreaH / 2 - camera[1];
        int[] m = motion[PLAYER];
        if (m != null) {
            int px = m[0] + halfW, py = m[1] + halfH;
            if (id == SHADOW && ax == px && ay == py) {
                inPlayer = true;
            }
            if (SceneCompositor.isHitMark(id) && Math.abs(ax - px) <= NEAR && Math.abs(ay - py) <= NEAR) {
                return PLAYER;
            }
            if (inPlayer && Math.abs(ax - px) <= NEAR && Math.abs(ay - py) <= NEAR) {
                return PLAYER;
            }
        }
        m = motion[ENEMY];
        if (m != null && ax == m[0] + halfW && ay == m[1] + halfH && frameOf(ENEMY, id) >= 0) {
            return ENEMY;
        }
        for (int i = CREATURE; i <= BOSS; i++) {
            m = motion[i];
            if (m != null && ax == m[0] + halfW && ay == m[1] + halfH) {
                return i;
            }
        }
        return -1;
    }

    private static int frameOf(int who, int id) {
        int[][] frames = LightBridge.actorFrames(who);
        int facing = motion[who][2];
        if (frames == null || facing < 1 || facing >= frames.length) {
            return -1;
        }
        for (int i = 0; i < frames[facing].length; i++) {
            if (frames[facing][i] == id) {
                return i;
            }
        }
        return -1;
    }

    static boolean place(Image img, int drawX, int drawY, int cx, int cy, int cw, int ch) {
        sync();
        if (camera == null) {
            return false;
        }
        int id = LightBridge.spriteAt(img, cx - drawX, cy - drawY, cw, ch);
        short[] a = id < 0 ? null : LightBridge.spriteAttr(id);
        if (a == null || LightBridge.isTileSprite(id)) {
            inPlayer = false;
            return false;
        }
        int ax = drawX + a[0] + a[4], ay = drawY + a[1] + a[5];
        int who = owner(id, ax, ay);
        if (who < 0) {
            return false;
        }
        if (who == CREATURE || who == BOSS) {
            ghostImage[who] = img;
            ghostSprite[who] = a;
            ghostX[who] = motion[who][0] + offX[who];
            ghostY[who] = motion[who][1] + offY[who];
            ghostSeen[who] = Gdx.graphics.getFrameId();
        }
        x = drawX;
        y = drawY;
        clipX = cx;
        clipY = cy;
        clipW = cw;
        clipH = ch;
        boolean carried = who == PLAYER && id != SHADOW && !SceneCompositor.isHitMark(id) && frameOf(PLAYER, id) < 0;
        dx = carried ? snapped(offX[who] + swingX) : offX[who];
        dy = carried ? snapped(offY[who] + swingY) : offY[who];
        int wanted = who == PLAYER || who == ENEMY ? wanted(who, id) : id;
        short[] b = wanted == id || cw != a[2] || ch != a[3] ? null : LightBridge.spriteAttr(wanted);
        if (b != null && LightBridge.spriteImage(wanted) == img) {
            clipX = ax - b[4];
            clipY = ay - b[5];
            clipW = b[2];
            clipH = b[3];
            x = clipX - b[0];
            y = clipY - b[1];
        }
        return true;
    }

    private static int wanted(int who, int id) {
        int[][] frames = LightBridge.actorFrames(who);
        return frameOf(who, id) < 0 || pose[who] >= frames[motion[who][2]].length ? id : frames[motion[who][2]][pose[who]];
    }
}
