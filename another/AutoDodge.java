static final double ARROW_GROW = 0.3;
static final int LOOKAHEAD = 40;
static final double FADE_BLOCKS = 4.5;
static final int RINGS = 48;
static final double STRAFE_TICKS = 4.5;
static final int STRAFE_MIN = 6, STRAFE_RANDOM = 8;
static final int STEADY_TICKS = 40;
static final int RELEASE_AT = 12;

String scriptName = "";

Map<Integer, Integer> drawTicks = new HashMap<>();
HashSet<Integer> drawing = new HashSet<>();
Map<Integer, Trail> trails = new HashMap<>();
Map<Integer, Float> zoneAlpha = new HashMap<>();

int mode = 0;
int calmTicks = 99;
double lag;
boolean releasing;
int strafeSide = 1, strafeTicks, strafeAge;
HashSet<Integer> leaders = new HashSet<>();
boolean keepReleased;
long statsSent;
long nextProbe;
double measuredPing = -1;
Random random = new Random();
Map<Long, Double> blocks = new HashMap<>();
float moveForward, moveStrafe;
double dirX, dirZ;
boolean rotated;
float flickYaw;
double floorY;
long lastFrame;

static class Trail {
    List<Vec3> points = new ArrayList<>();
    boolean own, moving;
    float alpha = 1;
    Entity arrow;
}

void onLoad() {
    modules.registerDescription("Dodges incoming arrows.");
    modules.registerButton("Silent flick", true);
    modules.registerSlider("Clearance", " blocks", 0.4, 0.1, 0.8, 0.05);
    modules.registerButton("Auto ping", true);
    modules.registerSlider("Ping", "ms", 100, 0, 300, 10);
    modules.registerButton("Strafe close shooters", true);
    modules.registerButton("Stop using item", true);
    modules.registerButton("Dodge zone", true);
    modules.registerSlider("Zone radius", " blocks", 20, 5, 40, 1);
    modules.registerButton("Arrow trails", true);
}

void onEnable() {
    scriptName = getScriptName();
    reset();
}

void onDisable() {
    reset();
}

void reset() {
    drawTicks.clear();
    drawing.clear();
    if (releasing) releaseDone();
    statsSent = 0;
    nextProbe = 0;
    measuredPing = -1;
    strafeTicks = 0;
    leaders.clear();
    calmTicks = 99;
    trails.clear();
    zoneAlpha.clear();
    mode = 0;
    rotated = false;
    lastFrame = 0;
}

void onWorldJoin(Entity entity) {
    if (entity.isUser) reset();
}

boolean onPacketReceived(SPacket packet) {
    long sent = statsSent;
    if (sent != 0 && packet != null && packet.name.startsWith("S37")) {
        double ping = client.time() - sent;
        statsSent = 0;
        measuredPing = measuredPing < 0 ? ping : measuredPing * 0.6 + ping * 0.4;
    }
    return true;
}

void onPreUpdate() {
    mode = 0;
    rotated = false;
    calmTicks++;
    blocks.clear();
    Entity me = client.getPlayer();
    if (me == null) return;
    Vec3 pos = me.getPosition();
    if (me.onGround()) floorY = pos.y;
    lag = getPing(me) / 50;

    Entity shooter = trackShooters(me);
    List<Vec3[]> threats = trackArrows(pos);
    if (releasing && calmTicks > 3 && !keepReleased) releaseDone();
    keepReleased = false;
    if (me.isDead() || me.isRiding() || client.isFlying() || !client.getScreen().isEmpty()) return;
    if (!threats.isEmpty() && dodge(me, pos, threats)) return;
    if (shooter != null && calmTicks > 2 && modules.getButton(scriptName, "Strafe close shooters")) strafe(me, pos, shooter);
}

boolean dodge(Entity me, Vec3 pos, List<Vec3[]> threats) {
    double clearance = modules.getSlider(scriptName, "Clearance");
    int[] wide = {Math.max(0, (int) Math.floor(lag - 0.5)), (int) Math.floor(lag + 1.4)};
    int[] narrow = {(int) Math.floor(lag), (int) Math.floor(lag + 0.99)};

    float forward = (keybinds.isPressed("forward") ? 1 : 0) - (keybinds.isPressed("back") ? 1 : 0);
    float strafe = (keybinds.isPressed("left") ? 1 : 0) - (keybinds.isPressed("right") ? 1 : 0);
    Vec3[] threat = null;
    int soonest = Integer.MAX_VALUE;
    for (Vec3[] path : threats) {
        int hit = hitTick(me, Collections.singletonList(path), forward, strafe, me.getYaw(), false, clearance, wide, 99);
        if (hit >= 0 && hit < soonest) {
            soonest = hit;
            threat = path;
        }
    }
    if (threat == null) return false;

    double ux = threat[1].x - threat[0].x, uz = threat[1].z - threat[0].z;
    double len = Math.sqrt(ux * ux + uz * uz);
    if (len < 1.0E-4) return false;
    double nx = uz / len, nz = -ux / len;
    double offset = (pos.x - threat[0].x) * nx + (pos.z - threat[0].z) * nz;
    Vec3 motion = client.getMotion();
    double drift = motion.x * nx + motion.z * nz;
    int first;
    if (calmTicks <= 2) first = nx * dirX + nz * dirZ >= 0 ? 1 : -1;
    else if (Math.abs(offset + drift * 2) < 0.1) first = nx * dirX + nz * dirZ > 0 ? -1 : 1;
    else first = offset + drift * 2 > 0 ? 1 : -1;

    boolean using = me.isUsingItem();
    boolean canFlick = modules.getButton(scriptName, "Silent flick") && me.onGround() && !using && !me.isSneaking();
    double tight = Math.min(0.1, clearance);

    if (tryDodge(me, threats, nx, nz, first, false, clearance, wide, 99)) return true;
    if (using && modules.getButton(scriptName, "Stop using item")) {
        releasing = true;
        keybinds.setPressed("use", false);
    }
    int slowTicks = releasing ? 1 : 99;
    double[] margins = {tight, tight, 0, -0.1, -0.2, -0.3, -0.4, -0.5};
    for (int i = 0; i < margins.length; i++) {
        int[] window = i == 0 ? wide : narrow;
        if (tryDodge(me, threats, nx, nz, first, false, margins[i], window, slowTicks)) return true;
        if (canFlick && tryDodge(me, threats, nx, nz, first, true, margins[i], window, slowTicks)) return true;
    }
    if (hitTick(me, threats, 0, 0, me.getYaw(), false, 0, narrow, 99) == -1) return true;
    float[] keys = keysFor(nx * first, nz * first, me.getYaw());
    if (hasGround(pos.x + nx * first, pos.y, pos.z + nz * first)) start(canFlick ? 2 : 1, nx * first, nz * first, keys);
    return true;
}

boolean tryDodge(Entity me, List<Vec3[]> threats, double nx, double nz, int first, boolean flick, double margin, int[] window, int slowTicks) {
    for (int s : new int[]{first, -first}) {
        for (int angle : new int[]{0, 25, -25, 50, -50}) {
            double sin = Math.sin(Math.toRadians(angle)), cos = Math.cos(Math.toRadians(angle));
            double dx = (nx * cos - nz * sin) * s, dz = (nz * cos + nx * sin) * s;
            float[] keys = keysFor(dx, dz, me.getYaw());
            int hit = flick
                    ? hitTick(me, threats, 1, 0, yawOf(dx, dz), true, margin, window, slowTicks)
                    : hitTick(me, threats, keys[0], keys[1], me.getYaw(), false, margin, window, slowTicks);
            if (hit != -1) continue;
            start(flick ? 2 : 1, dx, dz, keys);
            return true;
        }
    }
    return false;
}

void start(int how, double dx, double dz, float[] keys) {
    mode = how;
    dirX = dx;
    dirZ = dz;
    moveForward = keys[0];
    moveStrafe = keys[1];
    calmTicks = 0;
}

void releaseDone() {
    releasing = false;
    if (keybinds.isMouseDown(1) && client.getScreen().isEmpty()) keybinds.setPressed("use", true);
}

void strafe(Entity me, Vec3 pos, Entity shooter) {
    if (keybinds.isPressed("left") || keybinds.isPressed("right")) return;
    Vec3 from = shooter.getPosition();
    double ux = pos.x - from.x, uz = pos.z - from.z, len = Math.sqrt(ux * ux + uz * uz);
    if (len < 1.5 || len > 3 * (lag + STRAFE_TICKS)) return;
    double nx = uz / len, nz = -ux / len;
    if (--strafeTicks <= 0) {
        strafeSide = -strafeSide;
        strafeAge = 0;
        strafeTicks = leaders.contains(shooter.entityId) ? STRAFE_MIN + random.nextInt(STRAFE_RANDOM) : STEADY_TICKS;
    }
    if (++strafeAge >= 6) {
        double aim = Math.toRadians(shooter.getYaw());
        double lead = (nz * Math.cos(aim) - nx * Math.sin(aim)) * len * strafeSide;
        double middle = 0.2 * (len / 6 - 2 - lag / 2 - (2 + lag) / 2);
        boolean leads = lead > middle;
        if (leads != leaders.contains(shooter.entityId)) {
            if (leads) leaders.add(shooter.entityId);
            else leaders.remove(shooter.entityId);
            strafeTicks = leads ? Math.min(strafeTicks, 1 + random.nextInt(4)) : STEADY_TICKS;
        }
    }
    if (!canStep(pos, nx * strafeSide, nz * strafeSide)) {
        strafeSide = -strafeSide;
        strafeTicks = STRAFE_MIN;
        strafeAge = 0;
        if (!canStep(pos, nx * strafeSide, nz * strafeSide)) return;
    }
    if (drawTicks.get(shooter.entityId) >= RELEASE_AT && modules.getButton(scriptName, "Stop using item")) {
        keepReleased = true;
        if (me.isUsingItem()) {
            releasing = true;
            keybinds.setPressed("use", false);
        }
    }
    float[] keys = keysFor(nx * strafeSide, nz * strafeSide, me.getYaw());
    mode = 1;
    moveForward = keys[0];
    moveStrafe = keys[1];
}

boolean canStep(Vec3 p, double dx, double dz) {
    return hasGround(p.x + dx * 1.3, p.y, p.z + dz * 1.3) && !solid(p.x + dx * 0.8, p.y + 0.6, p.z + dz * 0.8) && !solid(p.x + dx * 0.8, p.y + 1.6, p.z + dz * 0.8);
}

Entity trackShooters(Entity me) {
    Vec3 pos = me.getPosition();
    Entity closest = null;
    double best = 32;
    for (Entity enemy : world.getPlayerEntities()) {
        if (enemy.isUser || enemy.entityId == me.entityId) continue;
        ItemStack held = enemy.getHeldItem();
        if (held == null || !held.type.equals("ItemBow") || !enemy.isUsingItem() || enemy.isDead()) {
            drawing.remove(enemy.entityId);
            continue;
        }
        drawTicks.put(enemy.entityId, drawing.add(enemy.entityId) ? 1 : drawTicks.get(enemy.entityId) + 1);
        Vec3 from = enemy.getPosition();
        double off = Math.abs(yawOf(pos.x - from.x, pos.z - from.z) - enemy.getYaw()) % 360;
        double distance = from.distanceTo(pos);
        if (Math.min(off, 360 - off) < 30 && distance < best && !client.isFriend(enemy.getName())) {
            best = distance;
            closest = enemy;
        }
    }
    return closest;
}

double getPing(Entity me) {
    double fallback = modules.getSlider(scriptName, "Ping");
    if (!modules.getButton(scriptName, "Auto ping") || client.isSingleplayer()) return client.isSingleplayer() ? 0 : fallback;
    long now = client.time();
    if (now >= nextProbe) {
        nextProbe = now + 8000;
        statsSent = now;
        client.sendPacketNoEvent(new C16("REQUEST_STATS"));
    }
    return measuredPing >= 0 ? Math.min(measuredPing, 500) : fallback;
}

float[] getRotations(float yaw, float pitch) {
    if (mode != 2) return null;
    Entity me = client.getPlayer();
    Vec3 p = me.getPosition();
    double eye = p.y + me.getEyeHeight();
    double drop = Math.tan(Math.toRadians(Math.max(-80, Math.min(80, me.getPitch())))) * 10;
    float[] rotations = client.getRotations(new Vec3(p.x + dirX * 10, eye - drop, p.z + dirZ * 10));
    if (rotations == null) return null;
    rotated = true;
    flickYaw = rotations[0];
    return rotations;
}

Float getMovementYaw(float yaw) {
    return rotated ? Float.valueOf(flickYaw) : null;
}

void onPostPlayerInput() {
    if (mode == 0) return;
    if (mode == 2 && rotated) {
        boolean fix = modules.getButton("Settings", "Movement fix");
        client.setForward(fix ? moveForward : 1);
        client.setStrafe(fix ? moveStrafe : 0);
        client.setSprinting(true);
        client.setJump(true);
        return;
    }
    client.setForward(moveForward);
    client.setStrafe(moveStrafe);
}

void onPostMotion() {
    rotated = false;
}

List<Vec3[]> trackArrows(Vec3 me) {
    List<Vec3[]> paths = new ArrayList<>();
    for (Trail trail : trails.values()) trail.moving = false;

    for (Entity entity : world.getEntities()) {
        if (!entity.type.equals("EntityArrow") || entity.isDead()) continue;
        Vec3 pos = entity.getPosition(), last = entity.getLastPosition();
        double vx, vy, vz;
        boolean fresh = entity.getTicksExisted() == 0;
        if (fresh) {
            double power = 3 * drawPower(pos), yaw = Math.toRadians(entity.getYaw()), pitch = Math.toRadians(entity.getPitch());
            vx = Math.sin(yaw) * Math.cos(pitch) * power;
            vy = Math.sin(pitch) * power;
            vz = Math.cos(yaw) * Math.cos(pitch) * power;
            last = pos;
        } else {
            vx = (pos.x - last.x) * 0.99;
            vy = (pos.y - last.y) * 0.99 - 0.05;
            vz = (pos.z - last.z) * 0.99;
            if (vx * vx + vz * vz < 1.0E-4 && Math.abs(pos.y - last.y) < 1.0E-3) continue;
        }

        Trail trail = trails.get(entity.entityId);
        if (trail == null) {
            trail = new Trail();
            trail.arrow = entity;
            trail.own = entity.getTicksExisted() <= 2 && Math.min(pos.distanceTo(me), last.distanceTo(me)) < 2.5
                    && vx * (me.x - last.x) + vz * (me.z - last.z) <= 0.5;
            if (!fresh) trail.points.add(last);
            trails.put(entity.entityId, trail);
        }
        trail.moving = true;
        trail.points.add(pos);

        if (trail.own || vx * (me.x - pos.x) + vz * (me.z - pos.z) <= 0) continue;
        paths.add(predict(pos, vx, vy, vz));
    }
    return paths;
}

double drawPower(Vec3 arrow) {
    double best = 4;
    int ticks = 20;
    for (Entity player : world.getPlayerEntities()) {
        double distance = player.getPosition().distanceTo(arrow);
        if (player.isUser || distance >= best || !drawTicks.containsKey(player.entityId)) continue;
        best = distance;
        ticks = drawTicks.get(player.entityId);
    }
    double f = ticks / 20.0;
    return Math.max(0.3, Math.min(1, (f * f + f * 2) / 3));
}

Vec3[] predict(Vec3 pos, double vx, double vy, double vz) {
    List<Vec3> path = new ArrayList<>();
    path.add(pos);
    double x = pos.x, y = pos.y, z = pos.z;
    for (int i = 0; i < LOOKAHEAD; i++) {
        boolean stopped = false;
        for (int k = 1; k <= 4 && !stopped; k++) {
            stopped = solid(x + vx * k / 4, y + vy * k / 4, z + vz * k / 4);
        }
        x += vx;
        y += vy;
        z += vz;
        path.add(new Vec3(x, y, z));
        if (stopped) break;
        vx *= 0.99;
        vy = vy * 0.99 - 0.05;
        vz *= 0.99;
    }
    return path.toArray(new Vec3[0]);
}

int hitTick(Entity me, List<Vec3[]> paths, float forward, float strafe, float yaw, boolean flick, double margin, int[] window, int slowTicks) {
    double half = 0.3 + ARROW_GROW + margin;
    Vec3 p = me.getPosition(), m = client.getMotion();
    double x = p.x, y = p.y, z = p.z, mx = m.x, my = m.y, mz = m.z;
    boolean ground = me.onGround();
    double speed = me.getMoveAttribute();
    boolean sprinting = me.isSprinting();
    if (sprinting && forward < 0.8f) {
        speed /= 1.3;
        sprinting = false;
    }
    if (flick && !sprinting) {
        speed *= 1.3;
        sprinting = true;
    }
    boolean using = me.isUsingItem();
    double sneak = me.isSneaking() ? 0.3 : 1;
    double sin = Math.sin(Math.toRadians(yaw)), cos = Math.cos(Math.toRadians(yaw));
    boolean moving = forward != 0 || strafe != 0, hadGround = hasGround(x, y, z);

    int ticks = 0;
    for (Vec3[] path : paths) ticks = Math.max(ticks, path.length - 1 - window[0]);

    for (int i = 0; i < ticks; i++) {
        if (flick && i == 0) {
            my = 0.42;
            mx -= sin * 0.2;
            mz += cos * 0.2;
        }
        double slow = using && i < slowTicks ? sneak * 0.2 : sneak;
        double f = forward * 0.98 * slow, s = strafe * 0.98 * slow, length = Math.sqrt(f * f + s * s);
        if (length > 1) {
            f /= length;
            s /= length;
        }
        double accel = ground ? speed : sprinting ? 0.026 : 0.02;
        mx += (s * cos - f * sin) * accel;
        mz += (f * cos + s * sin) * accel;
        double friction = ground ? 0.546 : 0.91;

        if (solid(x + mx + Math.signum(mx) * 0.3, y + 0.6, z) || solid(x + mx + Math.signum(mx) * 0.3, y + 1.6, z)) mx = 0;
        if (solid(x, y + 0.6, z + mz + Math.signum(mz) * 0.3) || solid(x, y + 1.6, z + mz + Math.signum(mz) * 0.3)) mz = 0;
        x += mx;
        z += mz;
        if (!ground || flick && i == 0) {
            ground = false;
            y += my;
            if (my < 0 && solid(x, y - 0.01, z)) {
                y = Math.floor(y - 0.01) + 1;
                my = 0;
                ground = true;
            } else {
                my = (my - 0.08) * 0.98;
            }
        }
        mx *= friction;
        mz *= friction;

        if (moving && hadGround && !hasGround(x, y, z)) return -3;
        for (Vec3[] path : paths) {
            for (int a = i + window[0]; a <= i + window[1] && a + 1 < path.length; a++) {
                if (crosses(path[a], path[a + 1], x, y, z, half)) return i;
            }
        }
    }
    return -1;
}

boolean crosses(Vec3 a, Vec3 b, double x, double y, double z, double half) {
    double[] from = {a.x, a.y, a.z}, to = {b.x, b.y, b.z};
    double[] min = {x - half, y - ARROW_GROW, z - half}, max = {x + half, y + 1.8 + ARROW_GROW, z + half};
    double enter = 0, exit = 1;
    for (int i = 0; i < 3; i++) {
        double d = to[i] - from[i];
        if (Math.abs(d) < 1.0E-9) {
            if (from[i] < min[i] || from[i] > max[i]) return false;
            continue;
        }
        double t1 = (min[i] - from[i]) / d, t2 = (max[i] - from[i]) / d;
        enter = Math.max(enter, Math.min(t1, t2));
        exit = Math.min(exit, Math.max(t1, t2));
        if (enter > exit) return false;
    }
    return true;
}

float[] keysFor(double dx, double dz, float yaw) {
    double sin = Math.sin(Math.toRadians(yaw)), cos = Math.cos(Math.toRadians(yaw));
    float[] best = {0, 0};
    double bestDot = -2;
    for (int f = -1; f <= 1; f++) {
        for (int s = -1; s <= 1; s++) {
            if (f == 0 && s == 0) continue;
            double dot = ((s * cos - f * sin) * dx + (f * cos + s * sin) * dz) / Math.sqrt(f * f + s * s);
            if (dot > bestDot + 1.0E-6) {
                bestDot = dot;
                best = new float[]{f, s};
            }
        }
    }
    return best;
}

float yawOf(double dx, double dz) {
    return (float) Math.toDegrees(Math.atan2(-dx, dz));
}

boolean hasGround(double x, double y, double z) {
    for (int i = 0; i <= 4; i++) {
        for (int c = 0; c < 4; c++) {
            if (solid(x + (c % 2 == 0 ? -0.3 : 0.3), y - 0.1 - i, z + (c < 2 ? -0.3 : 0.3))) return true;
        }
    }
    return false;
}

boolean solid(double x, double y, double z) {
    int bx = (int) Math.floor(x), by = (int) Math.floor(y), bz = (int) Math.floor(z);
    long key = (bx & 0x3FFFFFFL) << 38 | (bz & 0x3FFFFFFL) << 12 | by & 0xFFFL;
    Double height = blocks.get(key);
    if (height == null) {
        Block block = world.getBlockAt(bx, by, bz);
        height = passable(block.type) ? 0 : block.type.endsWith("Slab") ? block.height : 1;
        blocks.put(key, height);
    }
    return y - by < height;
}

boolean passable(String type) {
    switch (type) {
        case "BlockAir":
        case "BlockTallGrass":
        case "BlockDoublePlant":
        case "BlockYellowFlower":
        case "BlockRedFlower":
        case "BlockDeadBush":
        case "BlockSapling":
        case "BlockMushroom":
        case "BlockReed":
        case "BlockVine":
        case "BlockStaticLiquid":
        case "BlockDynamicLiquid":
        case "BlockTorch":
        case "BlockRedstoneTorch":
        case "BlockRedstoneWire":
        case "BlockStandingSign":
        case "BlockWallSign":
        case "BlockBannerStanding":
        case "BlockBannerHanging":
        case "BlockLever":
        case "BlockButtonStone":
        case "BlockButtonWood":
        case "BlockRail":
        case "BlockFire":
        case "BlockTripWire":
        case "BlockSnow":
        case "BlockCarpet":
            return true;
    }
    return false;
}

void onRenderWorld(float partialTicks) {
    Entity me = client.getPlayer();
    long now = client.time();
    float dt = lastFrame == 0 ? 0 : Math.min(200, now - lastFrame);
    lastFrame = now;
    float ease = (float) Math.pow(0.5, dt / 45);

    Vec3 camera = render.getPosition();
    gl.push();
    gl.blend(true);
    gl.texture2d(false);
    gl.lighting(false);
    gl.cull(false);
    gl.alpha(false);
    gl.depthMask(false);

    if (modules.getButton(scriptName, "Dodge zone")) drawZones(me, camera, partialTicks, ease);
    if (modules.getButton(scriptName, "Arrow trails")) drawTrails(camera, partialTicks, ease);
    else trails.values().removeIf(trail -> !trail.moving);

    gl.resetColor();
    gl.depthMask(true);
    gl.alpha(true);
    gl.cull(true);
    gl.texture2d(true);
    gl.blend(false);
    gl.pop();
}

void drawZones(Entity me, Vec3 camera, float partialTicks, float ease) {
    Vec3 mine = lerp(me.getLastPosition(), me.getPosition(), partialTicks);
    double radius = modules.getSlider(scriptName, "Zone radius");
    HashSet<Integer> seen = new HashSet<>();
    for (Entity enemy : world.getPlayerEntities()) {
        if (enemy.isUser || enemy.entityId == me.entityId || enemy.isDead()) continue;
        ItemStack held = enemy.getHeldItem();
        boolean drawing = held != null && held.type.equals("ItemBow") && enemy.isUsingItem() && !client.isFriend(enemy.getName());
        float alpha = zoneAlpha.containsKey(enemy.entityId) ? zoneAlpha.get(enemy.entityId) : 0;
        float target = drawing ? 1 : 0;
        alpha = target + (alpha - target) * ease;
        seen.add(enemy.entityId);
        zoneAlpha.put(enemy.entityId, alpha);
        if (alpha < 0.01f) continue;

        Vec3 pos = lerp(enemy.getLastPosition(), enemy.getPosition(), partialTicks);
        double reach = Math.max(radius, Math.hypot(mine.x - pos.x, mine.z - pos.z));
        double toMe = Math.toDegrees(Math.atan2(mine.z - pos.z, mine.x - pos.x));
        drawZone(pos.x - camera.x, floorY + 0.02 - camera.y, pos.z - camera.z, reach, Math.round(toMe / 5) * 5, alpha);
    }
    zoneAlpha.keySet().retainAll(seen);
}

void drawZone(double x, double y, double z, double radius, double center, float alpha) {
    double start = Math.max(0, radius - FADE_BLOCKS), step = (radius - start) / RINGS;
    double[] cos = new double[10], sin = new double[10];
    for (int i = 0; i < 10; i++) {
        double angle = Math.toRadians(center - 22.5 + i * 5);
        cos[i] = Math.cos(angle);
        sin[i] = Math.sin(angle);
    }
    gl.begin(7);
    for (int r = 0; r < RINGS; r++) {
        double in = start + r * step, out = in + step;
        gl.color(95 / 255f, 1f, 170 / 255f, 0.8f * alpha * (r + 0.5f) / RINGS);
        for (int i = 0; i < 9; i++) {
            gl.vertex3(x + cos[i] * in, y, z + sin[i] * in);
            gl.vertex3(x + cos[i] * out, y, z + sin[i] * out);
            gl.vertex3(x + cos[i + 1] * out, y, z + sin[i + 1] * out);
            gl.vertex3(x + cos[i + 1] * in, y, z + sin[i + 1] * in);
        }
    }
    gl.end();
}

void drawTrails(Vec3 camera, float partialTicks, float ease) {
    Iterator<Trail> it = trails.values().iterator();
    while (it.hasNext()) {
        Trail trail = it.next();
        if (!trail.moving) trail.alpha *= Math.sqrt(ease);
        if (trail.alpha < 0.02f) {
            it.remove();
            continue;
        }
        if (trail.own) continue;

        Vec3 end = trail.arrow.getPosition();
        Vec3 head = trail.moving && trail.arrow.getTicksExisted() > 0 ? lerp(trail.arrow.getLastPosition(), end, partialTicks) : end;
        gl.lineSmooth(true);
        gl.lineWidth(1.5f);
        gl.color(1f, 0.92f, 0.86f, 0.8f * trail.alpha);
        gl.begin(3);
        for (int i = 0; i < trail.points.size(); i++) {
            Vec3 p = trail.points.get(i);
            gl.vertex3(p.x - camera.x, p.y - camera.y, p.z - camera.z);
        }
        gl.vertex3(head.x - camera.x, head.y - camera.y, head.z - camera.z);
        gl.end();
        gl.lineSmooth(false);

        if (trail.moving) {
            box(head.x - camera.x, head.y - camera.y, head.z - camera.z, 0.25, 0.45f);
            box(head.x - camera.x, head.y - camera.y, head.z - camera.z, 0.35, 0.15f);
        }
    }
}

void box(double x, double y, double z, double h, float alpha) {
    gl.color(1f, 0.92f, 0.88f, alpha);
    gl.begin(7);
    for (int axis = 0; axis < 3; axis++) {
        for (int s = -1; s <= 1; s += 2) {
            for (int c = 0; c < 4; c++) {
                double a = c == 0 || c == 3 ? -h : h, b = c < 2 ? -h : h;
                gl.vertex3(x + (axis == 0 ? s * h : a), y + (axis == 1 ? s * h : axis == 0 ? a : b), z + (axis == 2 ? s * h : b));
            }
        }
    }
    gl.end();
}

Vec3 lerp(Vec3 from, Vec3 to, float t) {
    return new Vec3(from.x + (to.x - from.x) * t, from.y + (to.y - from.y) * t, from.z + (to.z - from.z) * t);
}
