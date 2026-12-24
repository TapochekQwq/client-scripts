/*
    Basketball.java — a throwable, physically simulated basketball with real hoops.

    Hold the throw key to charge, release to shoot. Place a hoop by looking at a
    block and pressing the hoop key. Score detection handles 2pt / 3pt / swish.

    Multiplayer runs over Hypixel party chat: the thrower simulates their own
    ball and is the sole authority on whether a shot scored. Remote clients start
    an identical local simulation the moment the throw message arrives (no
    timestamps — cross-machine clocks can't be trusted), so remote balls trail
    the thrower's view by roughly the chat round-trip. Raw payloads are hidden
    from chat by cancelling them in onChat.
*/

// ---------------------------------------------------------------- constants

static final String TAG = "BBALL";

// Ball tuple layout (no class declarations allowed in scripts, so Object[]).

static final int B_POS = 0, B_PREV = 1, B_VEL = 2, B_OWNER = 3, B_ORIGIN = 4,
                 B_SPAWN = 5, B_RIM = 6, B_LOCAL = 7, B_REST = 8, B_SPIN = 9,
                 B_TRAIL = 10, B_DONE = 11, B_COLOR = 12;
static final int B_LEN = 13;

// Colour codes stored in B_COLOR: a packed 0xRRGGBB, or one of these.
static final int COLOR_AUTO = -1, COLOR_RAINBOW = -2;

static final int MAX_BALLS      = 16;
static final long BALL_LIFETIME = 9000L;   // ms before a ball despawns
static final int  REST_TICKS    = 18;      // ticks at rest before despawn
static final long THROW_COOLDOWN = 800L;
static final long SEND_SPACING   = 1500L;  // min ms between chat sends (anti-kick)
static final int  CHARGE_TICKS   = 20;     // ticks to reach full charge

static final double RING_RADIUS = 0.55;
static final double DRAG        = 0.992;
static final int    RING_SEGS   = 24;

// Per-player ball colours, chosen by name hash so every client agrees.
// Instance fields, not static — the bundled examples only prove object
// initialisers on instance fields (Quickbuy) and primitives on static ones.
int[] PALETTE = {
    0xFFFF8C1A, 0xFF33CCFF, 0xFF66FF66, 0xFFFF66CC, 0xFFFFE044, 0xFFAA66FF
};
static final int SEAM_COLOR  = 0xFF201008;
static final int HOOP_COLOR  = 0xFFFF4422;
static final int NET_COLOR   = 0xCCF0F0F0;
static final int BOARD_COLOR = 0xFFFFFFFF;
static final int ARC_COLOR   = 0x88FFDD55;

// Blocks a ball passes straight through.
HashSet<String> PASSABLE = new HashSet<>(Arrays.asList(
    "air", "water", "flowing_water", "lava", "flowing_lava", "tallgrass",
    "deadbush", "yellow_flower", "red_flower", "double_plant", "sapling",
    "torch", "redstone_torch", "unlit_redstone_torch", "ladder", "vine",
    "wheat", "carrots", "potatoes", "reeds", "web", "fire", "snow_layer",
    "rail", "golden_rail", "detector_rail", "activator_rail", "waterlily",
    "brown_mushroom", "red_mushroom", "lever", "stone_button", "wooden_button",
    "tripwire", "tripwire_hook", "portal", "redstone_wire", "sign",
    "wall_sign", "standing_sign", "banner", "wall_banner", "item_frame"
));

// ---------------------------------------------------------------- state

List<Object[]> balls        = new ArrayList<>();
List<Object[]> popups       = new ArrayList<>();   // {String text, Long spawn, Integer color}
List<String>   sendQueue    = new ArrayList<>();
Map<String, Integer> scores = new HashMap<>();

Vec3   hoopPos   = null;
float  hoopYaw   = 0f;
double hoopBaseY = 0;

double charge      = 0;
boolean charging   = false;
// Random-enough session id appended to every payload, so our own echo is
// recognised even when the chat name differs from getName().
String myId        = "";
long lastThrow     = 0;
long lastSend      = 0;
long flashTime     = 0;
int  flashColor    = 0;
int  swishCount    = 0;

// Cached HUD geometry (recomputed only when the screen size changes).
int cachedW = -1, cachedH = -1;
float chargeX1, chargeY1, chargeX2, chargeY2;

// ---------------------------------------------------------------- lifecycle

void onLoad() {
    modules.registerDescription("Throwable basketball with real hoops, physics and party-synced scoring.");
    modules.registerSlider("Throw Key", "", 0, new String[] { "V", "B", "N", "G", "R", "F" });
    modules.registerSlider("Hoop Key",  "", 0, new String[] { "H", "J", "K", "Y" });
    modules.registerSlider("Transport", "", 0, new String[] { "Party", "Solo" });
    modules.registerSlider("Throw Power", "", 1.00, 0.50, 2.00, 0.05);
    modules.registerSlider("Gravity", "", 0.035, 0.010, 0.100, 0.005);
    modules.registerSlider("Bounce", "", 0.55, 0.00, 0.90, 0.05);
    modules.registerSlider("Ball Size", "", 0.35, 0.15, 0.80, 0.05);
    modules.registerSlider("Ball Color", "", 0, new String[] {
        "Auto", "Orange", "Red", "Yellow", "Green", "Cyan", "Blue",
        "Purple", "Pink", "White", "Rainbow", "Custom" });
    modules.registerSlider("Custom Hue", "", 30, 0, 360, 1);
    modules.registerSlider("Trail", "", 18, 0, 40, 1);
    modules.registerSlider("3PT Distance", " blocks", 12, 5, 30, 1);
    modules.registerSlider("Style", "", 0, new String[] { "Solid", "Wireframe" });
    modules.registerButton("Glow", true);
    modules.registerButton("Player Collision", true);
    modules.registerButton("Swish Bonus", true);
    modules.registerButton("Sounds", true);
    modules.registerButton("Scoreboard", true);

    myId = "i" + Long.toString(client.time() % 2000000000L, 36);
    loadHoop();
}

void onEnable() {
    client.print("&6[Basketball] &fLoaded. Look at a block and press the hoop key to place a hoop.");
    if (hoopPos != null) client.print("&6[Basketball] &7Hoop restored at " + fmtPos(hoopPos));
}

void onDisable() {
    // Nothing may render or transmit after toggle-off.
    balls.clear();
    popups.clear();
    sendQueue.clear();
    charge = 0;
    charging = false;
    flashTime = 0;
}

// ---------------------------------------------------------------- input

void onKey(String keyName, int keyCode, boolean state, boolean inGui) {
    if (!state || inGui || !world.exists()) return;
    if (keyCode == hoopKeyCode()) placeHoop();
}

int throwKeyCode() {
    switch ((int) modules.getSlider(getScriptName(), "Throw Key")) {
        case 0: return 47;  // V
        case 1: return 48;  // B
        case 2: return 49;  // N
        case 3: return 34;  // G
        case 4: return 19;  // R
        default: return 33; // F
    }
}

int hoopKeyCode() {
    switch ((int) modules.getSlider(getScriptName(), "Hoop Key")) {
        case 0: return 35;  // H
        case 1: return 36;  // J
        case 2: return 37;  // K
        default: return 21; // Y
    }
}

void placeHoop() {
    Object[] hit = client.raycastBlock(6.0);
    if (hit == null) {
        client.print("&6[Basketball] &cLook at a block within 6 blocks to place a hoop.");
        return;
    }
    Vec3 block = (Vec3) hit[0];
    Entity me = client.getPlayer();
    if (me == null) return;

    // Rim sits two blocks above the targeted block, centred on it.
    hoopPos   = new Vec3(Math.floor(block.x) + 0.5, Math.floor(block.y) + 3.0, Math.floor(block.z) + 0.5);
    hoopBaseY = Math.floor(block.y) + 1.0;
    hoopYaw   = me.getYaw();

    saveHoop();
    send("H " + n(hoopPos.x) + " " + n(hoopPos.y) + " " + n(hoopPos.z) + " " + n(hoopYaw) + " " + n(hoopBaseY));
    client.print("&6[Basketball] &aHoop placed at " + fmtPos(hoopPos));
    playSound("random.orb", 0.8f, 1.6f);
}

// ---------------------------------------------------------------- tick

void onPreUpdate() {
    if (!world.exists()) return;

    flushQueue();
    updateCharge();
    stepBalls();
}

void updateCharge() {
    boolean gui = !client.getScreen().isEmpty();
    boolean down = !gui && keybinds.isKeyDown(throwKeyCode());

    if (down) {
        charging = true;
        charge = Math.min(1.0, charge + 1.0 / CHARGE_TICKS);
    } else if (charging) {
        charging = false;
        if (charge > 0.08 && client.time() - lastThrow > THROW_COOLDOWN) throwBall(charge);
        charge = 0;
    }
}

void throwBall(double power) {
    Entity me = client.getPlayer();
    if (me == null) return;

    lastThrow = client.time();

    Vec3 eye = me.getPosition().translate(0, me.getEyeHeight(), 0);
    double ry = Math.toRadians(me.getYaw());
    double rp = Math.toRadians(me.getPitch());
    double dx = -Math.sin(ry) * Math.cos(rp);
    double dy = -Math.sin(rp);
    double dz =  Math.cos(ry) * Math.cos(rp);

    // Charge maps onto shot distance: ~0.36 reaches 5 blocks, ~0.95 reaches 20.
    // Faster than ~1.0 flattens the arc until the scoring window is sub-degree.
    double speed = (0.30 + 0.65 * power) * modules.getSlider(getScriptName(), "Throw Power");
    Vec3 origin = eye.translate(dx * 0.4, dy * 0.4, dz * 0.4);
    Vec3 vel    = new Vec3(dx * speed, dy * speed, dz * speed);

    int colorCode = localColorCode();
    spawnBall(me.getName(), origin, vel, true, colorCode);
    playSound("random.bow", 0.9f, 1.1f + (float) power * 0.4f);

    // Colour travels with the throw — remote clients cannot derive a chosen
    // colour the way they can derive the name-hash default.
    send("T " + n(origin.x) + " " + n(origin.y) + " " + n(origin.z) + " "
             + n(vel.x)    + " " + n(vel.y)    + " " + n(vel.z)
             + " " + colorToken(colorCode));
}

void spawnBall(String owner, Vec3 origin, Vec3 vel, boolean local, int colorCode) {
    if (balls.size() >= MAX_BALLS) balls.remove(0);

    Object[] b = new Object[B_LEN];
    b[B_COLOR]  = colorCode;
    b[B_POS]    = origin;
    b[B_PREV]   = origin;
    b[B_VEL]    = vel;
    b[B_OWNER]  = owner;
    b[B_ORIGIN] = origin;
    b[B_SPAWN]  = client.time();
    b[B_RIM]    = Boolean.FALSE;
    b[B_LOCAL]  = local;
    b[B_REST]   = 0;
    b[B_SPIN]   = 0.0;
    b[B_TRAIL]  = new ArrayList<Vec3>();
    b[B_DONE]   = Boolean.FALSE;
    balls.add(b);
}

void stepBalls() {
    double gravity = modules.getSlider(getScriptName(), "Gravity");
    double bounce  = modules.getSlider(getScriptName(), "Bounce");
    double radius  = modules.getSlider(getScriptName(), "Ball Size");
    int trailMax   = (int) modules.getSlider(getScriptName(), "Trail");
    long now       = client.time();

    Iterator<Object[]> it = balls.iterator();
    while (it.hasNext()) {
        Object[] b = it.next();

        if (now - (Long) b[B_SPAWN] > BALL_LIFETIME || (Integer) b[B_REST] > REST_TICKS) {
            it.remove();
            continue;
        }

        Vec3 pos = (Vec3) b[B_POS];
        Vec3 vel = (Vec3) b[B_VEL];
        b[B_PREV] = pos;

        vel = new Vec3(vel.x * DRAG, (vel.y - gravity) * DRAG, vel.z * DRAG);

        // Per-axis sweep so the ball slides along surfaces instead of sticking.
        double px = pos.x, py = pos.y, pz = pos.z;
        double vx = vel.x, vy = vel.y, vz = vel.z;
        boolean hitGround = false;

        double nx = px + vx;
        if (solid(nx + Math.signum(vx) * radius, py, pz)) { vx = -vx * bounce; } else { px = nx; }

        double ny = py + vy;
        if (solid(px, ny + Math.signum(vy) * radius, pz)) {
            if (vy < 0) hitGround = true;
            vy = -vy * bounce;
        } else { py = ny; }

        double nz = pz + vz;
        if (solid(px, py, nz + Math.signum(vz) * radius)) { vz = -vz * bounce; } else { pz = nz; }

        Vec3 next = new Vec3(px, py, pz);
        vel = new Vec3(vx, vy, vz);

        // Rim + backboard.
        Object[] rimResult = collideHoop(next, vel, radius, bounce);
        if (rimResult != null) {
            next = (Vec3) rimResult[0];
            vel  = (Vec3) rimResult[1];
            if ((Boolean) rimResult[2]) b[B_RIM] = Boolean.TRUE;
        }

        if (modules.getButton(getScriptName(), "Player Collision")) {
            Object[] pr = collidePlayers(next, vel, radius, bounce, (String) b[B_OWNER]);
            if (pr != null) { next = (Vec3) pr[0]; vel = (Vec3) pr[1]; }
        }

        // Rest detection.
        double horiz = Math.sqrt(vel.x * vel.x + vel.z * vel.z);
        if (hitGround && Math.abs(vel.y) < 0.06 && horiz < 0.04) {
            b[B_REST] = (Integer) b[B_REST] + 1;
            vel = new Vec3(vel.x * 0.6, 0, vel.z * 0.6);
        } else {
            b[B_REST] = 0;
        }

        b[B_POS] = next;
        b[B_VEL] = vel;
        b[B_SPIN] = (Double) b[B_SPIN] + horiz * 6.0 + 0.05;

        List<Vec3> trail = (List<Vec3>) b[B_TRAIL];
        trail.add(next);
        while (trail.size() > trailMax) trail.remove(0);

        // Only the thrower's client scores — keeps every scoreboard in agreement.
        if (!(Boolean) b[B_DONE] && (Boolean) b[B_LOCAL]) checkScore(b);
    }
}

boolean solid(double x, double y, double z) {
    Block block = world.getBlockAt((int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z));
    if (block == null || block.name == null) return false;
    return !PASSABLE.contains(block.name.toLowerCase());
}

// Returns {Vec3 pos, Vec3 vel, Boolean touchedRim} or null.
Object[] collideHoop(Vec3 pos, Vec3 vel, double radius, double bounce) {
    if (hoopPos == null) return null;

    double dx = pos.x - hoopPos.x;
    double dz = pos.z - hoopPos.z;
    double dist = Math.sqrt(dx * dx + dz * dz);

    // Rim: a thin torus around the ring.
    if (Math.abs(pos.y - hoopPos.y) < radius + 0.06 && dist > 0.0001) {
        if (Math.abs(dist - RING_RADIUS) < radius * 0.75) {
            // Radial normal: push the ball clear of the rim on whichever side it
            // entered, then reflect velocity about that normal.
            double nrx = dx / dist, nrz = dz / dist;
            double push = (dist < RING_RADIUS) ? -1 : 1;
            double clear = RING_RADIUS + push * radius * 0.8;
            Vec3 out = new Vec3(hoopPos.x + nrx * clear, pos.y, hoopPos.z + nrz * clear);

            double vDot = vel.x * nrx + vel.z * nrz;
            Vec3 nv = new Vec3((vel.x - 2 * vDot * nrx) * bounce, vel.y * bounce,
                               (vel.z - 2 * vDot * nrz) * bounce);
            return new Object[] { out, nv, Boolean.TRUE };
        }
    }

    // Backboard: a flat panel behind and above the rim. Geometry is shared with
    // the renderer via BOARD_* so the collider matches what you can see.
    Vec3 back = backDir();
    Vec3 boardCenter = new Vec3(hoopPos.x + back.x * BOARD_DIST, hoopPos.y + BOARD_Y,
                                hoopPos.z + back.z * BOARD_DIST);
    double along = (pos.x - boardCenter.x) * back.x + (pos.z - boardCenter.z) * back.z;
    Vec3 right = new Vec3(-back.z, 0, back.x);
    double side = (pos.x - boardCenter.x) * right.x + (pos.z - boardCenter.z) * right.z;
    double up   = pos.y - boardCenter.y;

    if (Math.abs(along) < radius && Math.abs(side) < BOARD_HW && Math.abs(up) < BOARD_HH) {
        // Reflect about the board normal, then damp the whole vector.
        double vAlong = vel.x * back.x + vel.z * back.z;
        Vec3 nv = new Vec3((vel.x - 2 * vAlong * back.x) * bounce, vel.y * 0.9,
                           (vel.z - 2 * vAlong * back.z) * bounce);
        double sign = along >= 0 ? 1 : -1;
        Vec3 out = new Vec3(boardCenter.x + back.x * radius * sign, pos.y, boardCenter.z + back.z * radius * sign);
        return new Object[] { out, nv, Boolean.TRUE };
    }
    return null;
}

Object[] collidePlayers(Vec3 pos, Vec3 vel, double radius, double bounce, String owner) {
    List<Entity> players = world.getPlayerEntities();
    if (players == null) return null;
    for (Entity e : players) {
        if (e == null || e.isDead()) continue;
        String name = e.getName();
        if (name == null) continue;
        // Never bounce off the thrower — the ball starts inside their hitbox.
        if (name.equals(owner)) continue;

        Vec3 p = e.getPosition();
        double dx = pos.x - p.x;
        double dz = pos.z - p.z;
        double d  = Math.sqrt(dx * dx + dz * dz);
        double r  = e.getWidth() / 2.0 + radius;

        if (d < r && d > 0.0001 && pos.y > p.y - 0.2 && pos.y < p.y + e.getHeight() + 0.2) {
            Vec3 out = new Vec3(p.x + (dx / d) * r, pos.y, p.z + (dz / d) * r);
            double vDot = (vel.x * dx + vel.z * dz) / d;
            Vec3 nv = new Vec3((vel.x - 2 * vDot * (dx / d)) * bounce, vel.y * 0.95,
                               (vel.z - 2 * vDot * (dz / d)) * bounce);
            return new Object[] { out, nv };
        }
    }
    return null;
}

void checkScore(Object[] b) {
    if (hoopPos == null) return;

    Vec3 prev = (Vec3) b[B_PREV];
    Vec3 pos  = (Vec3) b[B_POS];

    // Must cross the rim plane travelling downward.
    if (!(prev.y > hoopPos.y && pos.y <= hoopPos.y)) return;

    double span = prev.y - pos.y;
    if (span <= 0.0001) return;
    double t  = (prev.y - hoopPos.y) / span;
    double cx = prev.x + (pos.x - prev.x) * t;
    double cz = prev.z + (pos.z - prev.z) * t;
    double d  = Math.sqrt((cx - hoopPos.x) * (cx - hoopPos.x) + (cz - hoopPos.z) * (cz - hoopPos.z));
    if (d > RING_RADIUS * 0.92) return;

    b[B_DONE] = Boolean.TRUE;

    Vec3 origin = (Vec3) b[B_ORIGIN];
    double shotDist = Math.sqrt((origin.x - hoopPos.x) * (origin.x - hoopPos.x)
                              + (origin.z - hoopPos.z) * (origin.z - hoopPos.z));
    int points = shotDist >= modules.getSlider(getScriptName(), "3PT Distance") ? 3 : 2;
    boolean swish = !(Boolean) b[B_RIM];
    if (swish && modules.getButton(getScriptName(), "Swish Bonus")) points += 1;

    applyScore((String) b[B_OWNER], points, swish, true);
    send("S " + points + " " + (swish ? 1 : 0));
}

void applyScore(String player, int points, boolean swish, boolean mine) {
    scores.put(player, scores.getOrDefault(player, 0) + points);
    if (swish) swishCount++;

    int color = swish ? 0xFFFFE044 : 0xFF66FF66;
    String label = (swish ? "&eSWISH! " : "&a") + "+" + points;
    popups.add(new Object[] { util.color(label + " &7" + player), client.time(), color });

    flashTime = client.time();
    flashColor = color;

    if (mine) {
        if (swish) { playSound("note.pling", 1.0f, 2.0f); playSound("random.levelup", 0.7f, 1.8f); }
        else       { playSound("random.levelup", 0.6f, 1.4f); }
    } else {
        playSound("random.pop", 0.5f, 1.5f);
    }
}

// ---------------------------------------------------------------- networking

boolean isSolo() {
    return ((int) modules.getSlider(getScriptName(), "Transport")) == 1;
}

void send(String payload) {
    if (isSolo()) return;
    if (sendQueue.size() > 6) sendQueue.remove(0);
    sendQueue.add(payload + " " + myId);
}

void flushQueue() {
    if (sendQueue.isEmpty()) return;
    long now = client.time();
    if (now - lastSend < SEND_SPACING) return;
    lastSend = now;
    client.chat("/pc " + TAG + " " + sendQueue.remove(0));
}

boolean onChat(String message, int type) {
    String msg = util.strip(message);
    int idx = msg.indexOf(TAG + " ");
    if (idx < 0) return true;

    // Parse defensively: find the tag anywhere rather than anchoring to a prefix,
    // since the exact party-chat format varies with rank tags.
    String sender = extractSender(msg.substring(0, idx));
    String body   = msg.substring(idx + TAG.length() + 1).trim();
    if (sender == null || sender.isEmpty()) return true;

    // Our own party messages echo back; the shot is already simulated locally.
    if (Arrays.asList(body.split(" ")).contains(myId) || sender.equalsIgnoreCase(myName())) return false;

    try {
        handlePayload(sender, body);
    } catch (Exception e) {
        return true;   // not one of ours after all — let it through
    }
    return false;
}

String extractSender(String head) {
    int colon = head.lastIndexOf(':');
    if (colon < 0) return null;
    // Drop rank tags like "[MVP+]", then take the first nick-shaped word.
    // Handles "Party > [MVP+] Name:" and "Party \u25b8 Name \u043f\u0438\u0448\u0435\u0442:".
    String left = head.substring(0, colon).replaceAll("\\[[^\\]]*\\]", " ");
    for (String word : left.split("\\s+")) {
        if (word.matches("[A-Za-z0-9_]{1,16}") && !word.equalsIgnoreCase("Party")) return word;
    }
    return null;
}

void handlePayload(String sender, String body) {
    String[] p = body.split(" ");
    if (p.length == 0) return;

    if (p[0].equals("T") && p.length >= 7) {
        Vec3 origin = new Vec3(Double.parseDouble(p[1]), Double.parseDouble(p[2]), Double.parseDouble(p[3]));
        Vec3 vel    = new Vec3(Double.parseDouble(p[4]), Double.parseDouble(p[5]), Double.parseDouble(p[6]));
        // Colour token is optional so an older sender still works.
        int colorCode = p.length >= 8 ? parseColorToken(p[7]) : COLOR_AUTO;
        spawnBall(sender, origin, vel, false, colorCode);
        playSound("random.bow", 0.5f, 1.2f);

    } else if (p[0].equals("S") && p.length >= 3) {
        applyScore(sender, Integer.parseInt(p[1]), p[2].equals("1"), false);

    } else if (p[0].equals("H") && p.length >= 6) {
        hoopPos   = new Vec3(Double.parseDouble(p[1]), Double.parseDouble(p[2]), Double.parseDouble(p[3]));
        hoopYaw   = Float.parseFloat(p[4]);
        hoopBaseY = Double.parseDouble(p[5]);
        saveHoop();
        client.print("&6[Basketball] &f" + sender + " &7placed a hoop at " + fmtPos(hoopPos));
    }
}

// ---------------------------------------------------------------- world render

// Note: render.bloom is a HUD post-process — every working example (hud2,
// jappylay) applies it around 2D drawing only. It does nothing out here, so
// the ball's glow is drawn manually as translucent shells instead.
void onRenderWorld(float partialTicks) {
    if (!world.exists()) return;

    if (hoopPos != null) drawHoop();
    for (Object[] b : balls) drawBall(b, partialTicks);
}

void drawBall(Object[] b, float pt) {
    Vec3 prev = (Vec3) b[B_PREV];
    Vec3 pos  = (Vec3) b[B_POS];
    Vec3 at   = lerp(prev, pos, pt);

    double r = modules.getSlider(getScriptName(), "Ball Size");
    int color = resolveColor(b);
    double spin = (Double) b[B_SPIN];

    drawTrail((List<Vec3>) b[B_TRAIL], prev, at, color);

    if (((int) modules.getSlider(getScriptName(), "Style")) == 0) {
        drawSolidBall(at, r, color, spin);
    } else {
        // Denser than a token wireframe: sparse rings shimmer badly as the
        // viewing angle changes, which reads as loose lines rather than a ball.
        drawWireSphere(at, r, 8, 20, color, 1.2f);
        drawSeams(at, r, spin, 2.0f);
    }
}

// A filled sphere needs raw immediate mode — the render helpers only draw
// lines. Inside onRenderWorld the modelview matrix has the camera at the
// origin, so translate by (world - camera) to land at the right spot.
void drawSolidBall(Vec3 at, double r, int color, double spin) {
    Vec3 cam = render.getPosition();
    if (cam == null) return;

    final int GL_QUAD_STRIP = 8, GL_LINE_STRIP = 3;
    int cr = (color >> 16) & 0xFF, cg = (color >> 8) & 0xFF, cb = color & 0xFF;
    boolean glow = modules.getButton(getScriptName(), "Glow");

    gl.push();
    gl.translate(at.x - cam.x, at.y - cam.y, at.z - cam.z);
    gl.rotate(Math.toDegrees(spin), 0.35, 1.0, 0.0);

    gl.texture2d(false);
    gl.lighting(false);
    gl.blend(true);
    gl.cull(false);

    int stacks = 12, slices = 18;
    // Solid body first, then the translucent halo shells with depth writes off —
    // otherwise the outer shell writes depth and punches a hole in the ball.
    int[] order = glow ? new int[] { 2, 1, 0 } : new int[] { 2 };
    for (int pi = 0; pi < order.length; pi++) {
        int pass = order[pi];
        double rr = pass == 0 ? r * 1.55 : pass == 1 ? r * 1.25 : r;
        int alpha = pass == 0 ? 26 : pass == 1 ? 48 : 255;
        gl.depthMask(pass == 2);

        for (int i = 0; i < stacks; i++) {
            double t0 = Math.PI * i / stacks, t1 = Math.PI * (i + 1) / stacks;
            double y0 = Math.cos(t0) * rr, r0 = Math.sin(t0) * rr;
            double y1 = Math.cos(t1) * rr, r1 = Math.sin(t1) * rr;

            gl.begin(GL_QUAD_STRIP);
            for (int j = 0; j <= slices; j++) {
                double ph = 2 * Math.PI * j / slices;
                double cx = Math.cos(ph), cz = Math.sin(ph);
                // Fake top-down lighting so it reads as a sphere, not a blob.
                shadeVertex(cr, cg, cb, alpha, y0 / rr);
                gl.vertex3(cx * r0, y0, cz * r0);
                shadeVertex(cr, cg, cb, alpha, y1 / rr);
                gl.vertex3(cx * r1, y1, cz * r1);
            }
            gl.end();
        }
    }

    // Seams, drawn just proud of the surface so they don't z-fight.
    gl.depthMask(true);
    gl.lineWidth(2.0);
    gl.color(32, 16, 8, 255);
    double sr = r * 1.01;
    for (int k = 0; k < 2; k++) {
        double ax = k == 0 ? 1 : 0, az = k == 0 ? 0 : 1;
        gl.begin(GL_LINE_STRIP);
        for (int s = 0; s <= 24; s++) {
            double a = 2 * Math.PI * s / 24;
            double c = Math.cos(a) * sr;
            gl.vertex3(c * ax, Math.sin(a) * sr, c * az);
        }
        gl.end();
    }

    // Restore the state the world renderer expects.
    gl.resetColor();
    gl.cull(true);
    gl.blend(false);
    gl.lighting(true);
    gl.texture2d(true);
    gl.pop();
}

void shadeVertex(int r, int g, int b, int a, double ny) {
    double f = 0.55 + 0.45 * (ny * 0.5 + 0.5);
    gl.color((int) Math.min(255, r * f), (int) Math.min(255, g * f), (int) Math.min(255, b * f), a);
}

void drawWireSphere(Vec3 c, double r, int rings, int segs, int color, float width) {
    for (int i = 1; i < rings; i++) {
        double theta = Math.PI * i / rings;
        double ry = r * Math.cos(theta);
        double rr = r * Math.sin(theta);
        Vec3 last = null;
        for (int s = 0; s <= segs; s++) {
            double a = 2 * Math.PI * s / segs;
            Vec3 p = new Vec3(c.x + Math.cos(a) * rr, c.y + ry, c.z + Math.sin(a) * rr);
            if (last != null) render.line3D(last, p, width, color);
            last = p;
        }
    }
}

// Two great circles in vertical planes — the detail that reads as a basketball.
void drawSeams(Vec3 c, double r, double spin, float width) {
    for (int k = 0; k < 2; k++) {
        double axis = spin + k * Math.PI / 2.0;
        double ax = Math.cos(axis), az = Math.sin(axis);
        Vec3 last = null;
        for (int s = 0; s <= 20; s++) {
            double a = 2 * Math.PI * s / 20;
            double cr = Math.cos(a) * r;
            Vec3 p = new Vec3(c.x + cr * ax, c.y + Math.sin(a) * r, c.z + cr * az);
            if (last != null) render.line3D(last, p, width, SEAM_COLOR);
            last = p;
        }
    }
}

// The newest stored point IS the ball's post-tick position, while `head` is
// interpolated between prev and it — joining those two draws a backwards
// segment that jitters every frame. Stop one short and join from `prev`.
void drawTrail(List<Vec3> trail, Vec3 prev, Vec3 head, int color) {
    if (trail.size() < 2) return;
    for (int i = 1; i < trail.size() - 1; i++) {
        float a = (float) i / trail.size();
        render.line3D(trail.get(i - 1), trail.get(i), 1.0f + a * 1.5f, withAlpha(color, a * 0.75f));
    }
    render.line3D(prev, head, 2.5f, withAlpha(color, 0.8f));
}

Vec3 backDir() {
    double r = Math.toRadians(hoopYaw);
    return new Vec3(-Math.sin(r), 0, Math.cos(r));
}

void drawHoop() {
    if (((int) modules.getSlider(getScriptName(), "Style")) == 0) drawSolidHoop();
    else                                                     drawWireHoop();

    // The net reads correctly as lines in either style — it is a net.
    double netDrop = 0.65, netInner = RING_RADIUS * 0.55;
    Vec3 lastInner = null;
    for (int s = 0; s <= 12; s++) {
        double a = 2 * Math.PI * s / 12;
        Vec3 top = new Vec3(hoopPos.x + Math.cos(a) * RING_RADIUS, hoopPos.y, hoopPos.z + Math.sin(a) * RING_RADIUS);
        Vec3 bot = new Vec3(hoopPos.x + Math.cos(a) * netInner, hoopPos.y - netDrop, hoopPos.z + Math.sin(a) * netInner);
        render.line3D(top, bot, 1.2f, NET_COLOR);
        if (lastInner != null) render.line3D(lastInner, bot, 1.0f, withAlpha(NET_COLOR, 0.6f));
        lastInner = bot;
    }

    // 3-point arc on the ground.
    double arc = modules.getSlider(getScriptName(), "3PT Distance");
    Vec3 lastArc = null;
    for (int s = 0; s <= 48; s++) {
        double a = 2 * Math.PI * s / 48;
        Vec3 p = new Vec3(hoopPos.x + Math.cos(a) * arc, hoopBaseY + 0.03, hoopPos.z + Math.sin(a) * arc);
        if (lastArc != null) render.line3D(lastArc, p, 1.5f, ARC_COLOR);
        lastArc = p;
    }

    // Expanding celebration rings.
    long since = client.time() - flashTime;
    if (since < 700) {
        float t = since / 700f;
        for (int i = 0; i < 3; i++) {
            double rr = RING_RADIUS + t * 2.5 + i * 0.35;
            int col = withAlpha(flashColor, (1f - t) * 0.7f);
            Vec3 lp = null;
            for (int s = 0; s <= RING_SEGS; s++) {
                double a = 2 * Math.PI * s / RING_SEGS;
                Vec3 p = new Vec3(hoopPos.x + Math.cos(a) * rr, hoopPos.y - t * 0.5, hoopPos.z + Math.sin(a) * rr);
                if (lp != null) render.line3D(lp, p, 2.0f, col);
                lp = p;
            }
        }
    }
}

// Board geometry is shared with collideHoop — if these drift apart the ball
// bounces off things you cannot see.
static final double BOARD_DIST = RING_RADIUS + 0.15;
static final double BOARD_HW = 0.9, BOARD_HH = 0.6, BOARD_Y = 0.55;

void drawWireHoop() {
    Vec3 last = null;
    for (int s = 0; s <= RING_SEGS; s++) {
        double a = 2 * Math.PI * s / RING_SEGS;
        Vec3 p = new Vec3(hoopPos.x + Math.cos(a) * RING_RADIUS, hoopPos.y, hoopPos.z + Math.sin(a) * RING_RADIUS);
        if (last != null) render.line3D(last, p, 3.0f, HOOP_COLOR);
        last = p;
    }

    Vec3 back = backDir();
    Vec3 right = new Vec3(-back.z, 0, back.x);
    Vec3 c = new Vec3(hoopPos.x + back.x * BOARD_DIST, hoopPos.y + BOARD_Y, hoopPos.z + back.z * BOARD_DIST);
    Vec3 tl = new Vec3(c.x - right.x * BOARD_HW, c.y + BOARD_HH, c.z - right.z * BOARD_HW);
    Vec3 tr = new Vec3(c.x + right.x * BOARD_HW, c.y + BOARD_HH, c.z + right.z * BOARD_HW);
    Vec3 bl = new Vec3(c.x - right.x * BOARD_HW, c.y - BOARD_HH, c.z - right.z * BOARD_HW);
    Vec3 br = new Vec3(c.x + right.x * BOARD_HW, c.y - BOARD_HH, c.z + right.z * BOARD_HW);
    render.line3D(tl, tr, 2.0f, BOARD_COLOR);
    render.line3D(tr, br, 2.0f, BOARD_COLOR);
    render.line3D(br, bl, 2.0f, BOARD_COLOR);
    render.line3D(bl, tl, 2.0f, BOARD_COLOR);
}

// Solid hoop: a real torus rim, a translucent backboard with a target square,
// and a support pole. Drawn in one matrix translated to the hoop position.
void drawSolidHoop() {
    Vec3 cam = render.getPosition();
    if (cam == null) { drawWireHoop(); return; }

    final int GL_QUAD_STRIP = 8, GL_QUADS = 7;
    Vec3 back = backDir();
    Vec3 right = new Vec3(-back.z, 0, back.x);
    double bx = back.x * BOARD_DIST, bz = back.z * BOARD_DIST;

    gl.push();
    gl.translate(hoopPos.x - cam.x, hoopPos.y - cam.y, hoopPos.z - cam.z);
    gl.texture2d(false);
    gl.lighting(false);
    gl.blend(true);
    gl.cull(false);
    gl.depthMask(true);

    // --- Rim: a torus swept around the ring radius.
    int major = 28, minor = 8;
    double tube = 0.055;
    int rr = (HOOP_COLOR >> 16) & 0xFF, rg = (HOOP_COLOR >> 8) & 0xFF, rb = HOOP_COLOR & 0xFF;
    for (int i = 0; i < major; i++) {
        double a0 = 2 * Math.PI * i / major, a1 = 2 * Math.PI * (i + 1) / major;
        gl.begin(GL_QUAD_STRIP);
        for (int j = 0; j <= minor; j++) {
            double b = 2 * Math.PI * j / minor;
            double ring = RING_RADIUS + tube * Math.cos(b);
            double ty = tube * Math.sin(b);
            shadeVertex(rr, rg, rb, 255, Math.sin(b));
            gl.vertex3(Math.cos(a0) * ring, ty, Math.sin(a0) * ring);
            gl.vertex3(Math.cos(a1) * ring, ty, Math.sin(a1) * ring);
        }
        gl.end();
    }

    // --- Support pole running from the ground up behind the board.
    glCylinder(back.x * (BOARD_DIST + 0.13), back.z * (BOARD_DIST + 0.13),
               hoopBaseY - hoopPos.y, BOARD_Y + BOARD_HH, 0.07, 10, 74, 74, 82);

    // --- Backboard face: translucent, so depth writes stay off.
    gl.depthMask(false);
    gl.begin(GL_QUADS);
    gl.color(230, 232, 240, 92);
    gl.vertex3(bx - right.x * BOARD_HW, BOARD_Y + BOARD_HH, bz - right.z * BOARD_HW);
    gl.vertex3(bx + right.x * BOARD_HW, BOARD_Y + BOARD_HH, bz + right.z * BOARD_HW);
    gl.vertex3(bx + right.x * BOARD_HW, BOARD_Y - BOARD_HH, bz + right.z * BOARD_HW);
    gl.vertex3(bx - right.x * BOARD_HW, BOARD_Y - BOARD_HH, bz - right.z * BOARD_HW);
    gl.end();
    gl.depthMask(true);

    // --- Opaque border and the target square sitting above the rim.
    gl.lineWidth(2.5);
    glRectOutline(bx, bz, right, BOARD_HW, BOARD_HH, BOARD_Y, 255, 255, 255, 255);
    glRectOutline(bx, bz, right, 0.30, 0.22, 0.22, 255, 130, 70, 255);

    gl.resetColor();
    gl.cull(true);
    gl.blend(false);
    gl.lighting(true);
    gl.texture2d(true);
    gl.pop();
}

// Vertical cylinder in the current matrix, shaded around its circumference.
void glCylinder(double cx, double cz, double y0, double y1, double radius,
                int sides, int r, int g, int b) {
    final int GL_QUAD_STRIP = 8;
    gl.begin(GL_QUAD_STRIP);
    for (int i = 0; i <= sides; i++) {
        double a = 2 * Math.PI * i / sides;
        double ca = Math.cos(a), sa = Math.sin(a);
        shadeVertex(r, g, b, 255, ca * 0.6);
        gl.vertex3(cx + ca * radius, y0, cz + sa * radius);
        gl.vertex3(cx + ca * radius, y1, cz + sa * radius);
    }
    gl.end();
}

// Rectangle outline in the vertical plane spanned by `right` and the Y axis.
void glRectOutline(double cx, double cz, Vec3 right, double hw, double hh,
                   double yc, int r, int g, int b, int a) {
    final int GL_LINE_STRIP = 3;
    gl.color(r, g, b, a);
    gl.begin(GL_LINE_STRIP);
    gl.vertex3(cx - right.x * hw, yc + hh, cz - right.z * hw);
    gl.vertex3(cx + right.x * hw, yc + hh, cz + right.z * hw);
    gl.vertex3(cx + right.x * hw, yc - hh, cz + right.z * hw);
    gl.vertex3(cx - right.x * hw, yc - hh, cz - right.z * hw);
    gl.vertex3(cx - right.x * hw, yc + hh, cz - right.z * hw);
    gl.end();
}

// ---------------------------------------------------------------- HUD

void onRenderTick(float partialTicks) {
    if (!world.exists()) return;

    int[] display = client.getDisplaySize();
    if (display[0] != cachedW || display[1] != cachedH) updateGeometry(display[0], display[1]);

    drawFlash(display[0], display[1]);
    drawCharge();
    drawPopups(display[0], display[1]);
    if (modules.getButton(getScriptName(), "Scoreboard")) drawScoreboard(display[0]);
}

void updateGeometry(int w, int h) {
    float barW = 120f, barH = 6f;
    chargeX1 = (w - barW) / 2f;
    chargeX2 = chargeX1 + barW;
    chargeY2 = h - 58f;
    chargeY1 = chargeY2 - barH;
    cachedW = w;
    cachedH = h;
}

void drawCharge() {
    if (charge <= 0.001) return;
    render.roundedRect(chargeX1 - 2, chargeY1 - 2, chargeX2 + 2, chargeY2 + 2, 3f, 0xAA000000);
    float fill = chargeX1 + (float) ((chargeX2 - chargeX1) * charge);
    int col = charge > 0.92 ? 0xFFFF4444 : blend(0xFFFFE044, 0xFFFF8C1A, (float) charge);
    render.roundedRect(chargeX1, chargeY1, fill, chargeY2, 2f, col);

    String label = "POWER " + (int) (charge * 100) + "%";
    render.text(util.color("&f" + label), chargeX1 + ((chargeX2 - chargeX1) - render.getFontWidth(label)) / 2f,
                chargeY1 - render.getFontHeight() - 3, 1.0f, 0xFFFFFFFF, true);
}

void drawFlash(int w, int h) {
    long since = client.time() - flashTime;
    if (since >= 250) return;
    render.rect(0, 0, w, h, withAlpha(flashColor, (1f - since / 250f) * 0.16f));
}

void drawPopups(int w, int h) {
    Iterator<Object[]> it = popups.iterator();
    int index = 0;
    while (it.hasNext()) {
        Object[] p = it.next();
        long age = client.time() - (Long) p[1];
        if (age > 2200) { it.remove(); continue; }

        float t = age / 2200f;
        String text = (String) p[0];
        float x = (w - render.getFontWidth(text) * 1.4f) / 2f;
        float y = h / 2f - 40 - index * 12 - t * 24f;
        render.text(text, x, y, 1.4f, withAlpha((Integer) p[2], 1f - t), true);
        index++;
    }
}

void drawScoreboard(int w) {
    if (scores.isEmpty()) return;

    List<Map.Entry<String, Integer>> list = new ArrayList<>(scores.entrySet());
    Collections.sort(list, (a, b) -> b.getValue() - a.getValue());

    int fh = render.getFontHeight();
    float rowH = fh + 3;
    float panelW = 104;
    float x2 = w - 6, x1 = x2 - panelW;
    float y1 = 34, y2 = y1 + rowH * (list.size() + 1) + 6;

    render.roundedRect(x1, y1, x2, y2, 4f, 0xB0111111);
    render.text(util.color("&6&lBASKETBALL"), x1 + 6, y1 + 5, 1.0f, 0xFFFFAA00, true);
    if (swishCount > 0) {
        String sw = swishCount + " SW";
        render.text(util.color("&e" + sw), x2 - 6 - render.getFontWidth(sw), y1 + 5, 1.0f, 0xFFFFE044, true);
    }

    float y = y1 + 5 + rowH;
    int rank = 0;
    for (Map.Entry<String, Integer> e : list) {
        String medal = rank == 0 ? "&e" : rank == 1 ? "&7" : "&8";
        String name = e.getKey();
        if (name.length() > 12) name = name.substring(0, 12);
        render.text(util.color(medal + name), x1 + 6, y, 1.0f, 0xFFFFFFFF, true);
        String pts = "" + e.getValue();
        render.text(util.color("&f" + pts), x2 - 6 - render.getFontWidth(pts), y, 1.0f, 0xFFFFFFFF, true);
        y += rowH;
        rank++;
    }
}

// ---------------------------------------------------------------- helpers

String myName() {
    Entity me = client.getPlayer();
    return me == null || me.getName() == null ? "" : me.getName();
}

// The default: derived from the name hash, so every client agrees on a given
// player's colour without anything being transmitted.
int colorFor(String name) {
    if (name == null || name.isEmpty()) return PALETTE[0];
    return PALETTE[Math.abs(name.hashCode()) % PALETTE.length];
}

// The local player's chosen colour, reduced to a code we can store and send.
int localColorCode() {
    String mode = modules.getSliderString(getScriptName(), "Ball Color");
    if (mode == null) return COLOR_AUTO;
    if (mode.equals("Auto"))    return COLOR_AUTO;
    if (mode.equals("Rainbow")) return COLOR_RAINBOW;
    if (mode.equals("Custom"))  return hueToRgb(modules.getSlider(getScriptName(), "Custom Hue"));
    if (mode.equals("Orange"))  return 0xFF8C1A;
    if (mode.equals("Red"))     return 0xFF3B30;
    if (mode.equals("Yellow"))  return 0xFFE044;
    if (mode.equals("Green"))   return 0x4CD964;
    if (mode.equals("Cyan"))    return 0x33CCFF;
    if (mode.equals("Blue"))    return 0x3B6BFF;
    if (mode.equals("Purple"))  return 0xAA66FF;
    if (mode.equals("Pink"))    return 0xFF66CC;
    if (mode.equals("White"))   return 0xF5F5F5;
    return COLOR_AUTO;
}

int hueToRgb(double degrees) {
    float h = (float) (((degrees % 360.0) + 360.0) % 360.0 / 360.0);
    return Color.getHSBColor(h, 0.85f, 1.0f).getRGB() & 0xFFFFFF;
}

// Live colour for a ball. Rainbow is resolved per frame so it actually cycles.
int resolveColor(Object[] b) {
    int code = (Integer) b[B_COLOR];
    if (code == COLOR_RAINBOW) return 0xFF000000 | hueToRgb((client.time() % 2400L) * 360.0 / 2400.0);
    if (code == COLOR_AUTO)    return colorFor((String) b[B_OWNER]);
    return 0xFF000000 | code;
}

String colorToken(int code) {
    if (code == COLOR_RAINBOW) return "R";
    if (code == COLOR_AUTO)    return "A";
    return Integer.toHexString(0x1000000 | (code & 0xFFFFFF)).substring(1);
}

int parseColorToken(String token) {
    if (token.equals("R")) return COLOR_RAINBOW;
    if (token.equals("A")) return COLOR_AUTO;
    try { return Integer.parseInt(token, 16) & 0xFFFFFF; }
    catch (Exception e) { return COLOR_AUTO; }
}

Vec3 lerp(Vec3 a, Vec3 b, float t) {
    return new Vec3(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t, a.z + (b.z - a.z) * t);
}

int withAlpha(int color, float mul) {
    int a = (int) Math.max(0, Math.min(255, ((color >> 24) & 0xFF) * mul));
    return (a << 24) | (color & 0xFFFFFF);
}

int blend(int c1, int c2, float t) {
    int r = (int) (((c1 >> 16) & 0xFF) * (1 - t) + ((c2 >> 16) & 0xFF) * t);
    int g = (int) (((c1 >> 8) & 0xFF) * (1 - t) + ((c2 >> 8) & 0xFF) * t);
    int b = (int) ((c1 & 0xFF) * (1 - t) + (c2 & 0xFF) * t);
    return 0xFF000000 | (r << 16) | (g << 8) | b;
}

void playSound(String name, float volume, float pitch) {
    if (!modules.getButton(getScriptName(), "Sounds")) return;
    try { client.playSound(name, volume, pitch); } catch (Exception ignored) {}
}

// Plain ASCII, 2dp — base64 emits +/= which risk tripping chat filters.
String n(double v) {
    return "" + util.round(v, 2);
}

String fmtPos(Vec3 v) {
    return (int) v.x + ", " + (int) v.y + ", " + (int) v.z;
}

void saveHoop() {
    if (hoopPos == null) return;
    config.set("bball_hoop", n(hoopPos.x) + "," + n(hoopPos.y) + "," + n(hoopPos.z) + "," + n(hoopYaw) + "," + n(hoopBaseY));
}

void loadHoop() {
    String raw = config.get("bball_hoop");
    if (raw == null || raw.isEmpty()) return;
    try {
        String[] p = raw.split(",");
        if (p.length < 5) return;
        hoopPos   = new Vec3(Double.parseDouble(p[0]), Double.parseDouble(p[1]), Double.parseDouble(p[2]));
        hoopYaw   = Float.parseFloat(p[3]);
        hoopBaseY = Double.parseDouble(p[4]);
    } catch (Exception e) {
        hoopPos = null;
    }
}
