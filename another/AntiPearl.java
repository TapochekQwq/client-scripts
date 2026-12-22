static final double PEARL_GRAVITY = 0.03;
static final double PEARL_DRAG = 0.99;
static final double PEARL_ENGAGE_RANGE = 96.0;
static final double FIREBALL_CENTER = 0.5;
static final int SUB_STEPS = 4;
static final int PITCH_ITERATIONS = 10;
static final long SLOT_SETTLE_MS = 60L;
static final String DEFAULTS_VERSION = "11";
static final double SPAWN_DELAY_BASE = 1.5;
static final String SCRIPT_VERSION = "v21";
static final double OWN_PEARL_RADIUS = 2.5;
static final int OWN_PEARL_TICKS = 20;
static final long PING_INTERVAL_MS = 5000L;
static final long MAX_SPAWN_DELAY = 8L;

Entity trackedPearl = null;
int trackedPearlId = -1;
int shotsFired = 0;
long lastShotAt = 0L;
long slotSwitchAt = 0L;
boolean shotPending = false;
long shotPendingAt = 0L;
long lastReportAt = 0L;

boolean pendingFire = false;
boolean rotationClaimed = false;
long preTicks = 0L;
long rotationTicks = 0L;
List<Long> pendingShotTicks = new ArrayList<Long>();
HashSet<Integer> seenFireballs = new HashSet<Integer>();
List<Double> delaySamples = new ArrayList<Double>();
double measuredLatency = -1.0;
double lastSpawnDelay = -1.0;
List<Vec3> recentEyes = new ArrayList<Vec3>();
long heldPearlTick = -100000L;
HashSet<Integer> checkedPearls = new HashSet<Integer>();
HashSet<Integer> ownPearls = new HashSet<Integer>();
long pingSentAt = 0L;
long lastPingAt = -PING_INTERVAL_MS;
double pingMs = -1.0;
Vec3 prevPearlStep = null;
boolean pearlCorrected = false;
int pearlGoodSteps = 0;
double spawnLag = -1.0;
StringBuilder dbg = null;
double orderingExtraTicks = 1.0;
float aimYaw = 0.0f;
float aimPitch = 0.0f;
int solutionTick = -1;
double solutionDistance = 0.0;
double solutionMiss = 0.0;
double bestMissSeen = 0.0;
double lastLatencyTicks = 0.0;
Vec3 lastPearlPos = null;
Vec3 lastPearlMotion = null;
double closestFireball = -1.0;
int pearlTicks = 0;

List<Vec3> pearlPathDebug = new ArrayList<Vec3>();
List<Vec3> firePathDebug = new ArrayList<Vec3>();
Vec3 aimPointDebug = null;
List<Vec3> shownPearlPath = new ArrayList<Vec3>();
List<Vec3> shownFirePath = new ArrayList<Vec3>();
Vec3 shownAim = null;

void onLoad() {
    modules.registerDescription("Fires a fireball to intercept a pearl in flight. (" + SCRIPT_VERSION + ")");
    modules.registerSlider("Max ticks", " t", 90.0, 5.0, 150.0, 5.0);
    modules.registerSlider("Min distance", " m", 1.0, 1.0, 12.0, 0.5);
    modules.registerSlider("Target", "", 0, new String[]{"Any pearl", "Incoming only", "Outgoing only"});
    modules.registerSlider("Launch speed", "", 1.0, 0.0, 3.0, 0.1);
    modules.registerSlider("Acceleration", "", 0.1, 0.0, 0.3, 0.01);
    modules.registerSlider("Drag", "", 0.95, 0.8, 1.0, 0.01);
    modules.registerSlider("Gravity", "", 0.0, 0.0, 0.05, 0.005);
    modules.registerSlider("Max miss", " m", 1.2, 0.2, 5.0, 0.1);
    modules.registerSlider("Shots", "", 2.0, 1.0, 3.0, 1.0);
    modules.registerSlider("Shot delay", " ms", 150.0, 100.0, 1000.0, 50.0);
    modules.registerSlider("Spawn height", " m", 1.6, 0.0, 1.8, 0.1);
    modules.registerSlider("Self lead", " %", 100.0, 0.0, 150.0, 10.0);
    modules.registerSlider("Extra lead", " t", 0.0, 0.0, 4.0, 0.5);
    modules.registerSlider("Latency", " ms", 0.0, 0.0, 600.0, 5.0);
    modules.registerButton("Auto switch", true);
    modules.registerButton("Require held fireball", false);
    modules.registerButton("Render prediction", false);
    modules.registerButton("Messages", true);
    modules.registerButton("Debug log", false);
}

void onDisable() {
    resetState();
}

void onEnable() {
    applyRecommendedDefaults();
}

void applyRecommendedDefaults() {
    if (DEFAULTS_VERSION.equals(config.get("pearlfireball_defaults"))) {
        return;
    }
    modules.setSlider(getScriptName(), "Max ticks", 90.0);
    modules.setSlider(getScriptName(), "Min distance", 1.0);
    modules.setSlider(getScriptName(), "Target", 0.0);
    modules.setSlider(getScriptName(), "Launch speed", 1.0);
    modules.setSlider(getScriptName(), "Acceleration", 0.1);
    modules.setSlider(getScriptName(), "Drag", 0.95);
    modules.setSlider(getScriptName(), "Gravity", 0.0);
    modules.setSlider(getScriptName(), "Max miss", 1.2);
    modules.setSlider(getScriptName(), "Shots", 2.0);
    modules.setSlider(getScriptName(), "Shot delay", 150.0);
    modules.setSlider(getScriptName(), "Spawn height", 1.6);
    modules.setSlider(getScriptName(), "Self lead", 100.0);
    modules.setSlider(getScriptName(), "Extra lead", 0.0);
    modules.setSlider(getScriptName(), "Latency", 0.0);
    modules.setButton(getScriptName(), "Auto switch", true);
    modules.setButton(getScriptName(), "Render prediction", false);
    modules.setButton(getScriptName(), "Messages", true);
    config.set("pearlfireball_defaults", DEFAULTS_VERSION);
}

void onPreUpdate() {
    preTicks++;
    pendingFire = false;

    if (!world.exists()) {
        resetState();
        return;
    }
    Entity player = client.getPlayer();
    if (player == null || !client.getScreen().isEmpty()) {
        return;
    }

    pingTick();
    trackOwnThrows(player);
    measureSpawnDelay(player);
    updateTrackedPearl(player);
    updateShownPearlPath();
    debugTick(player);
    if (trackedPearl == null || trackedPearl.isDead()) {
        return;
    }

    long now = client.time();
    if (shotPending) {
        if (isFireballNearby()) {
            shotPending = false;
            if (modules.getButton(getScriptName(), "Messages")) {
                client.print(util.color("&8\u00BB &7fireball &b#" + shotsFired + " &7confirmed"
                        + (lastSpawnDelay < 0.0 ? "" : " &8(spawn delay " + (int) lastSpawnDelay + "t, lead " + util.round(latencyTicks(), 1) + "t)")));
            }
        }
        else if (now - shotPendingAt > 500L) {
            shotPending = false;
        }
    }

    if (shotsFired >= (int) modules.getSlider(getScriptName(), "Shots")) {
        return;
    }

    if (modules.getButton(getScriptName(), "Require held fireball") && !isFireballStack(readStack(inventory.getSlot()))) {
        return;
    }
    int fireballSlot = findFireballSlot();
    if (fireballSlot == -1) {
        if (modules.getButton(getScriptName(), "Messages") && now - lastReportAt > 1000L) {
            lastReportAt = now;
            String hint = findFireballInInventory() >= 0 ? " &7(fireball is not in the hotbar)" : "";
            client.print(util.color("&8\u00BB &7no fireball in hotbar" + hint));
        }
        return;
    }

    if (!solveIntercept(player)) {
        if (modules.getButton(getScriptName(), "Messages") && now - lastReportAt > 1500L) {
            lastReportAt = now;
            client.print(util.color("&8\u00BB &7no solution &8| &7best miss &f" + util.round(bestMissSeen, 2) + "m"
                    + " &8| &7lead &f" + util.round(lastLatencyTicks, 1) + "t"));
        }
        return;
    }

    if (inventory.getSlot() != fireballSlot) {
        if (!modules.getButton(getScriptName(), "Auto switch")) {
            return;
        }
        if (now - slotSwitchAt < SLOT_SETTLE_MS) {
            return;
        }
        inventory.setSlot(fireballSlot);
        client.sendPacket(new C09(fireballSlot));
        slotSwitchAt = now;
        return;
    }

    if (shotsFired > 0 && now - lastShotAt < (long) modules.getSlider(getScriptName(), "Shot delay")) {
        return;
    }
    pendingFire = true;
}

// B4 u20 port: B4's rotation event is float[] getRotations(float, float).
float[] getRotations(float yaw, float pitch) {
    orderingExtraTicks = preTicks > rotationTicks ? 0.0 : 1.0;
    rotationTicks++;
    if (!pendingFire) {
        return null;
    }
    rotationClaimed = true;
    return new float[]{aimYaw, aimPitch};
}

void onPostMotion() {
    if (!rotationClaimed) {
        return;
    }
    rotationClaimed = false;
    if (!pendingFire) {
        return;
    }
    if (shotsFired >= (int) modules.getSlider(getScriptName(), "Shots")) {
        return;
    }

    pendingFire = false;
    keybinds.rightClick();
    shotsFired++;
    lastShotAt = client.time();
    pendingShotTicks.add(Long.valueOf(preTicks));
    shotPending = true;
    debugShot();
    shownFirePath = firePathDebug;
    shownAim = aimPointDebug;
    shotPendingAt = lastShotAt;

    if (modules.getButton(getScriptName(), "Messages")) {
        client.print(util.color("&8\u00BB &7shooting &b#" + shotsFired
                + " &7at &f" + util.round(solutionDistance, 1) + "m"
                + " &7eta &f" + solutionTick + "t"
                + " &7miss &f" + util.round(solutionMiss, 2)
                + " &7lead &f" + util.round(lastLatencyTicks, 1) + "t"));
    }
}

void onRenderWorld(float partialTicks) {
    if (!modules.getButton(getScriptName(), "Render prediction")) {
        return;
    }
    Entity player = client.getPlayer();
    if (player == null) {
        return;
    }
    Vec3 shift = renderShift(player, partialTicks);
    List<Vec3> pearlPath = shownPearlPath;
    Entity pearl = trackedPearl;
    if (pearl != null && pearlPath != null && !pearlPath.isEmpty()) {
        Vec3 drawnPearl = interpolated(pearl, partialTicks);
        if (drawnPearl != null) {
            List<Vec3> fromPearl = new ArrayList<Vec3>();
            fromPearl.add(drawnPearl);
            fromPearl.addAll(pearlPath);
            pearlPath = fromPearl;
        }
    }
    drawPath(pearlPath, 0xFFFFD700, shift);
    drawPath(shownFirePath, 0xFFFF3B30, shift);
    Vec3 aim = shownAim;
    if (aim != null) {
        drawLine(aim.offset(-0.35, 0.0, 0.0), aim.offset(0.35, 0.0, 0.0), 0xFF00FF88, shift);
        drawLine(aim.offset(0.0, -0.35, 0.0), aim.offset(0.0, 0.35, 0.0), 0xFF00FF88, shift);
        drawLine(aim.offset(0.0, 0.0, -0.35), aim.offset(0.0, 0.0, 0.35), 0xFF00FF88, shift);
    }
}

// render.line3D places a line's start relative to our raw position but its end relative to the
// interpolated camera; this moves the start by the difference so both ends sit still.
Vec3 renderShift(Entity player, float partialTicks) {
    Vec3 pos = player.getPosition();
    Vec3 view = interpolated(player, partialTicks);
    if (pos == null || view == null) {
        return new Vec3(0.0, 0.0, 0.0);
    }
    return new Vec3(pos.x - view.x, pos.y - view.y, pos.z - view.z);
}

Vec3 interpolated(Entity entity, float partialTicks) {
    Vec3 pos = entity.getPosition();
    Vec3 last = entity.getLastPosition();
    if (pos == null || last == null) {
        return pos;
    }
    return new Vec3(last.x + (pos.x - last.x) * partialTicks, last.y + (pos.y - last.y) * partialTicks, last.z + (pos.z - last.z) * partialTicks);
}

void drawLine(Vec3 from, Vec3 to, int color, Vec3 shift) {
    render.line3D(from.offset(shift.x, shift.y, shift.z), to, 2.0f, color);
}

void drawPath(List<Vec3> path, int color, Vec3 shift) {
    if (path == null || path.size() < 2) {
        return;
    }
    for (int index = 1; index < path.size(); index++) {
        drawLine(path.get(index - 1), path.get(index), color, shift);
    }
}

// the tracked pearl's predicted path from where it is now (same motion rule as solveIntercept)
void updateShownPearlPath() {
    Entity pearl = trackedPearl;
    if (pearl == null || pearl.isDead()) {
        return;
    }
    Vec3 origin = pearl.getPosition();
    Vec3 step = motionOf(pearl);
    if (origin == null || step == null || step.x * step.x + step.y * step.y + step.z * step.z < 0.01) {
        shownPearlPath = new ArrayList<Vec3>();
        return;
    }
    Vec3 motion = !pearlCorrected && pearlTicks < 12 && spawnLagValue() >= 0.5 ? step : pearlMotionOf(pearl);
    shownPearlPath = predictPearlPath(origin, motion, (int) modules.getSlider(getScriptName(), "Max ticks"));
}

void clearShown() {
    shownPearlPath = new ArrayList<Vec3>();
    shownFirePath = new ArrayList<Vec3>();
    shownAim = null;
}

void resetState() {
    clearShown();
    trackedPearl = null;
    trackedPearlId = -1;
    lastPearlPos = null;
    lastPearlMotion = null;
    closestFireball = -1.0;
    pearlTicks = 0;
    shotsFired = 0;
    lastShotAt = 0L;
    slotSwitchAt = 0L;
    shotPending = false;
    shotPendingAt = 0L;
    lastReportAt = 0L;
    pendingFire = false;
    rotationClaimed = false;
    solutionTick = -1;
    pearlPathDebug = new ArrayList<Vec3>();
    firePathDebug = new ArrayList<Vec3>();
    aimPointDebug = null;
}

void updateTrackedPearl(Entity player) {
    if (trackedPearl != null) {
        Entity current = findEntityById(trackedPearlId);
        if (current == null || current.isDead()) {
            reportResult(player);
            trackedPearl = null;
            trackedPearlId = -1;
            clearShown();
        }
        else {
            trackedPearl = current;
            Vec3 pos = current.getPosition();
            if (pos != null) {
                lastPearlPos = pos;
                lastPearlMotion = pearlMotionOf(current);
                learnSpawnLag(current);
                double fb = nearestFireball(pos);
                if (fb >= 0.0 && (closestFireball < 0.0 || fb < closestFireball)) {
                    closestFireball = fb;
                }
            }
            pearlTicks++;
        }
        return;
    }

    Vec3 playerPos = player.getPosition();
    if (playerPos == null) {
        return;
    }
    String mode = modules.getSliderString(getScriptName(), "Target");
    boolean incomingOnly = "Incoming only".equals(mode);
    boolean outgoingOnly = "Outgoing only".equals(mode);

    Entity newest = null;
    Entity newestIncoming = null;
    for (Entity entity : world.getEntities()) {
        if (entity == null || entity.isDead() || entity.type == null) {
            continue;
        }
        if (entity.type.indexOf("EnderPearl") < 0) {
            continue;
        }
        Vec3 pos = entity.getPosition();
        if (pos == null) {
            continue;
        }
        if (isOwnPearl(entity, pos)) {
            continue;
        }
        double distance = pos.distanceTo(playerPos);
        if (distance > PEARL_ENGAGE_RANGE) {
            continue;
        }
        boolean incoming = isApproaching(playerPos, pos, pearlMotionOf(entity));
        if (incomingOnly && !incoming) {
            continue;
        }
        if (outgoingOnly && incoming) {
            continue;
        }
        if (newest == null || entity.entityId > newest.entityId) {
            newest = entity;
        }
        if (incoming && (newestIncoming == null || entity.entityId > newestIncoming.entityId)) {
            newestIncoming = entity;
        }
    }

    Entity chosen = newestIncoming != null ? newestIncoming : newest;
    if (chosen == null) {
        if (modules.getButton(getScriptName(), "Messages") && client.time() - lastReportAt > 1000L) {
            lastReportAt = client.time();
            client.print(util.color("&8\u00BB &7no pearl tracked &8| &7projectiles nearby: &f" + describeProjectiles(playerPos)));
        }
        return;
    }

    trackedPearl = chosen;
    trackedPearlId = chosen.entityId;
    lastPearlPos = chosen.getPosition();
    lastPearlMotion = pearlMotionOf(chosen);
    prevPearlStep = motionOf(chosen);
    pearlCorrected = false;
    pearlGoodSteps = 0;
    closestFireball = -1.0;
    pearlTicks = 0;
    shotsFired = 0;
    shotPending = false;
    if (modules.getButton(getScriptName(), "Messages")) {
        Vec3 pos = chosen.getPosition();
        boolean incoming = pos != null && isApproaching(playerPos, pos, pearlMotionOf(chosen));
        client.print(util.color("&8\u00BB &7tracking pearl &b#" + chosen.entityId
                + " &7(" + (incoming ? "incoming" : "outgoing") + ", &f"
                + util.round(pos == null ? 0.0 : pos.distanceTo(playerPos), 1) + "m&7)"));
    }
}

boolean isApproaching(Vec3 playerPos, Vec3 pearlPos, Vec3 motion) {
    if (motion == null) {
        return false;
    }
    double deltaX = playerPos.x - pearlPos.x;
    double deltaY = playerPos.y - pearlPos.y;
    double deltaZ = playerPos.z - pearlPos.z;
    return deltaX * motion.x + deltaY * motion.y + deltaZ * motion.z > 0.0;
}

String describeProjectiles(Vec3 playerPos) {
    String result = "";
    for (Entity entity : world.getEntities()) {
        if (entity == null || entity.isLiving || entity.type == null || entity.isUser) {
            continue;
        }
        Vec3 pos = entity.getPosition();
        if (pos == null || pos.distanceTo(playerPos) > PEARL_ENGAGE_RANGE) {
            continue;
        }
        if (result.length() > 60) {
            return result + " ...";
        }
        result = result + entity.type + " ";
    }
    return result.isEmpty() ? "none" : result;
}

// Result of the tracked pearl once it disappears. A pearl that hits a fireball dies in mid-air and
// knocks the fireball away (the server deflects it, and the client often learns the fireball's new
// position a tick after the pearl is removed), so "intercepted" = died in the air, not at you, with a
// fireball having come close during the flight. A pearl that hits a block or reaches you is a miss.
void reportResult(Entity player) {
    debugFinish();
    if (!modules.getButton(getScriptName(), "Messages")) {
        return;
    }
    double fbAtEnd = lastPearlPos == null ? -1.0 : nearestFireball(lastPearlPos);
    double closest = closestFireball;
    if (fbAtEnd >= 0.0 && (closest < 0.0 || fbAtEnd < closest)) {
        closest = fbAtEnd;
    }
    Entity self = client.getPlayer();
    Vec3 playerPos = self == null ? null : self.getPosition();
    double fromYou = lastPearlPos == null || playerPos == null ? -1.0 : lastPearlPos.distanceTo(playerPos.offset(0.0, 0.9, 0.0));
    boolean inAir = diedInAir();
    boolean atYou = fromYou >= 0.0 && fromYou < 2.0;
    String id = "&b#" + trackedPearlId;
    String flight = " &8(" + pearlTicks + "t)";
    if (inAir && !atYou && closest >= 0.0 && closest < 4.5) {
        client.print(util.color("&8\u00BB &a\u2714 intercepted &7pearl " + id
                + " &7closest fireball &f" + util.round(closest, 2) + "m" + flight));
        return;
    }
    String where = lastPearlPos == null ? "" : atYou ? " &7reached you" : inAir ? " &7vanished in the air" : " &7landed &f" + util.round(fromYou, 1) + "m &7from you";
    if (shotsFired == 0) {
        client.print(util.color("&8\u00BB &c\u2718 not intercepted &7pearl " + id + " &7(no shot fired)" + where + flight));
        return;
    }
    client.print(util.color("&8\u00BB &c\u2718 missed &7pearl " + id + " &7after &f" + shotsFired + " &7shot" + (shotsFired == 1 ? "" : "s")
            + " &7closest fireball &f" + (closest < 0.0 ? "-" : util.round(closest, 2) + "m") + where + flight));
}

// true if nothing solid lies where the pearl was heading on its last tick
boolean diedInAir() {
    if (lastPearlPos == null) {
        return false;
    }
    Vec3 m = lastPearlMotion == null ? new Vec3(0.0, 0.0, 0.0) : lastPearlMotion;
    for (int i = 0; i <= 6; i++) {
        double k = i * 0.25;
        if (!isPassable(lastPearlPos.x + m.x * k, lastPearlPos.y + m.y * k, lastPearlPos.z + m.z * k)) {
            return false;
        }
    }
    return true;
}

double nearestFireball(Vec3 pos) {
    double best = -1.0;
    for (Entity entity : world.getEntities()) {
        if (entity == null || entity.isDead() || entity.type == null || entity.type.indexOf("Fireball") < 0) {
            continue;
        }
        Vec3 fp = entity.getPosition();
        if (fp == null) {
            continue;
        }
        double d = fp.distanceTo(pos);
        if (best < 0.0 || d < best) {
            best = d;
        }
    }
    return best;
}

String d3(double v) {
    return String.valueOf(util.round(v, 3));
}

String v3(Vec3 v) {
    return v == null ? "-,-,-" : d3(v.x) + "," + d3(v.y) + "," + d3(v.z);
}

void debugTick(Entity player) {
    if (!modules.getButton(getScriptName(), "Debug log") || trackedPearl == null || trackedPearl.isDead()) {
        return;
    }
    if (dbg == null) {
        dbg = new StringBuilder();
        dbg.append("H,").append(trackedPearlId).append(",").append(d3(latencyTicks())).append(",").append(d3(measuredLatency))
                .append(",").append(d3(lastSpawnDelay)).append(",").append(d3(modules.getSlider(getScriptName(), "Latency"))).append(",").append(SCRIPT_VERSION).append(";");
    }
    Vec3 me = player.getPosition();
    dbg.append("T,").append(preTicks).append(",").append(v3(trackedPearl.getPosition())).append(",").append(v3(me))
            .append(",").append(player.onGround() ? 1 : 0);
    for (Entity entity : world.getEntities()) {
        if (entity == null || entity.type == null || entity.type.indexOf("Fireball") < 0) {
            continue;
        }
        Vec3 pos = entity.getPosition();
        if (pos != null && me != null && pos.distanceTo(me) < 64.0) {
            dbg.append(",F").append(entity.entityId).append(",").append(v3(pos));
        }
    }
    dbg.append(";");
}

void debugShot() {
    if (dbg == null) {
        return;
    }
    Vec3 spawn = firePathDebug == null || firePathDebug.isEmpty() ? null : firePathDebug.get(0);
    dbg.append("S,").append(preTicks).append(",").append(d3(aimYaw)).append(",").append(d3(aimPitch)).append(",").append(solutionTick)
            .append(",").append(d3(solutionMiss)).append(",").append(d3(lastLatencyTicks)).append(",").append(v3(spawn))
            .append(",").append(v3(aimPointDebug)).append(";");
}

void debugFinish() {
    if (dbg == null) {
        return;
    }
    double fbAtEnd = lastPearlPos == null ? -1.0 : nearestFireball(lastPearlPos);
    dbg.append("E,").append(preTicks).append(",").append(diedInAir() ? 1 : 0).append(",").append(d3(closestFireball))
            .append(",").append(d3(fbAtEnd)).append(",").append(shotsFired).append(",").append(v3(lastPearlPos));
    int next = 0;
    try {
        String n = config.get("apdbg_next");
        next = n == null ? 0 : Integer.parseInt(n.trim());
    } catch (Exception ignored) {
        next = 0;
    }
    config.set("apdbg_" + next, dbg.toString());
    config.set("apdbg_next", String.valueOf((next + 1) % 40));
    if (modules.getButton(getScriptName(), "Messages")) {
        client.print(util.color("&8\u00BB &7debug log saved as &fapdbg_" + next + " &8(" + SCRIPT_VERSION + ")"));
    }
    dbg = null;
}

Entity findEntityById(int entityId) {
    for (Entity entity : world.getEntities()) {
        if (entity != null && entity.entityId == entityId) {
            return entity;
        }
    }
    return null;
}

boolean isFireballNearby() {
    Entity player = client.getPlayer();
    if (player == null) {
        return false;
    }
    Vec3 playerPos = player.getPosition();
    for (Entity entity : world.getEntities()) {
        if (entity == null || entity.type == null) {
            continue;
        }
        if (entity.type.indexOf("Fireball") < 0) {
            continue;
        }
        Vec3 pos = entity.getPosition();
        if (pos != null && pos.distanceTo(playerPos) < 24.0) {
            return true;
        }
    }
    return false;
}

int findFireballSlot() {
    for (int slot = 0; slot <= 8; slot++) {
        if (isFireballStack(readStack(slot))) {
            return slot;
        }
    }
    return -1;
}

int findFireballInInventory() {
    for (int slot = 9; slot <= 35; slot++) {
        if (isFireballStack(readStack(slot))) {
            return slot;
        }
    }
    return -1;
}

boolean isFireballStack(ItemStack stack) {
    if (stack == null || stack.stackSize <= 0) {
        return false;
    }
    String name = stack.name == null ? "" : stack.name.toLowerCase();
    if (name.indexOf("fire_charge") >= 0 || name.indexOf("fireball") >= 0 || name.indexOf("fire_ball") >= 0) {
        return true;
    }
    String display = stack.displayName == null ? "" : util.strip(stack.displayName).toLowerCase();
    return display.indexOf("fireball") >= 0 || display.indexOf("fire charge") >= 0 || display.indexOf("\u706B\u7403") >= 0;
}

ItemStack readStack(int slot) {
    try {
        return inventory.getStackInSlot(slot);
    }
    catch (Exception ignored) {
        return null;
    }
}

Vec3 predictSpawn(Entity player, Vec3 feet, double spawnHeight, double leadTicks) {
    Vec3 base = feet.offset(0.0, spawnHeight, 0.0);
    double scale = modules.getSlider(getScriptName(), "Self lead") / 100.0;
    double ticks = Math.max(0.0, leadTicks * scale);
    // the fireball spawns where the server has us at the throw: the position we last sent (see v17)
    if (ticks >= 0.0) {
        return base;
    }
    Vec3 motion = motionOf(player);
    if (motion == null) {
        return base;
    }
    boolean airborne = !player.onGround();
    double motionX = motion.x;
    double motionY = motion.y;
    double motionZ = motion.z;
    double leadX = 0.0;
    double leadY = 0.0;
    double leadZ = 0.0;
    int steps = (int) Math.ceil(ticks);
    for (int step = 0; step < steps; step++) {
        double fraction = Math.min(1.0, ticks - step);
        leadX += motionX * fraction;
        leadZ += motionZ * fraction;
        if (airborne) {
            leadY += motionY * fraction;
            motionY = (motionY - 0.08) * 0.98;
        }
        motionX *= 0.91;
        motionZ *= 0.91;
    }
    return base.offset(leadX, leadY, leadZ);
}

boolean solveIntercept(Entity player) {
    int maxTicks = (int) modules.getSlider(getScriptName(), "Max ticks");
    double minDistance = modules.getSlider(getScriptName(), "Min distance");
    double launchSpeed = modules.getSlider(getScriptName(), "Launch speed");
    double acceleration = modules.getSlider(getScriptName(), "Acceleration");
    double drag = modules.getSlider(getScriptName(), "Drag");
    double gravity = modules.getSlider(getScriptName(), "Gravity");
    double spawnHeight = modules.getSlider(getScriptName(), "Spawn height");
    double maxMiss = modules.getSlider(getScriptName(), "Max miss");

    Vec3 pearlOrigin = trackedPearl.getPosition();
    Vec3 pearlMotion = pearlMotionOf(trackedPearl);
    Vec3 observedStep = motionOf(trackedPearl);
    if (observedStep == null || observedStep.x * observedStep.x + observedStep.y * observedStep.y + observedStep.z * observedStep.z < 0.01) {
        // a new pearl's first client tick: no real motion observed yet
        return false;
    }
    if (!pearlCorrected && pearlTicks < 12 && spawnLagValue() >= 0.5) {
        // Hypixel: before the first position update the client's pearl lags one tick of drag + gravity
        pearlMotion = motionOf(trackedPearl);
    }
    if (pearlOrigin == null || pearlMotion == null) {
        return false;
    }

    List<Vec3> pearlPath = predictPearlPath(pearlOrigin, pearlMotion, maxTicks);
    pearlPathDebug = pearlPath;
    firePathDebug = new ArrayList<Vec3>();
    aimPointDebug = null;
    bestMissSeen = Double.MAX_VALUE;
    if (pearlPath.isEmpty()) {
        return false;
    }

    Vec3 feet = player.getPosition();
    if (feet == null) {
        return false;
    }
    double offset = latencyTicks() + orderingExtraTicks + modules.getSlider(getScriptName(), "Extra lead");
    lastLatencyTicks = offset;
    // the fireball's centre: its position is the bottom of its 1x1 hitbox
    Vec3 spawn = predictSpawn(player, feet, spawnHeight, offset).offset(0.0, FIREBALL_CENTER, 0.0);

    Vec3 bestTarget = null;
    List<Vec3> bestFlight = null;
    float bestYaw = 0.0f;
    float bestPitch = 0.0f;
    double bestDistance = 0.0;
    int bestIndex = -1;
    double bestMiss = maxMiss;
    double bestScore = Double.MAX_VALUE;

    for (int index = 1; index <= pearlPath.size(); index++) {
        Vec3 target = pearlPath.get(index - 1);
        double distance = spawn.distanceTo(target);
        if (distance < minDistance) {
            continue;
        }

        float yaw = yawTowards(spawn, target);
        float pitch = flightPitch(spawn, yaw, target, maxTicks, launchSpeed, acceleration, drag, gravity);
        List<Vec3> flight = simulateFlight(spawn, yaw, pitch, maxTicks, launchSpeed, acceleration, drag, gravity);
        double miss = timeAlignedMiss(flight, spawn, pearlPath, pearlOrigin, offset);

        if (miss < bestMissSeen) {
            bestMissSeen = miss;
        }
        if (miss > maxMiss + 0.3) {
            continue;
        }

        double earlyMiss = timeAlignedMiss(flight, spawn, pearlPath, pearlOrigin, Math.max(1.0, offset - 1.0));
        double lateMiss1 = timeAlignedMiss(flight, spawn, pearlPath, pearlOrigin, offset + 1.0);
        double lateMiss2 = timeAlignedMiss(flight, spawn, pearlPath, pearlOrigin, offset + 2.0);
        double lateMiss = Math.max(lateMiss1, lateMiss2) * 2.0;
        double score = Math.max(miss, Math.max(earlyMiss, lateMiss));
        if (miss > maxMiss) {
            continue;
        }
        if (score < bestScore - 0.05) {
            bestScore = score;
            bestMiss = miss;
            bestTarget = target;
            bestFlight = flight;
            bestYaw = yaw;
            bestPitch = pitch;
            bestDistance = distance;
            bestIndex = index;
        }
    }

    if (bestTarget == null || bestMiss > maxMiss) {
        return false;
    }
    if (isRayBlocked(spawn, bestTarget, bestYaw, bestPitch)) {
        return false;
    }

    aimYaw = bestYaw;
    aimPitch = bestPitch;
    aimPointDebug = bestTarget;
    firePathDebug = bestFlight;
    solutionTick = bestIndex;
    solutionDistance = bestDistance;
    solutionMiss = bestMiss;
    return true;
}

// Ticks from sending a throw until our fireball shows up near us (the first unseen fireball within 6 m
// of us after a throw belongs to the oldest pending throw).
void measureSpawnDelay(Entity player) {
    while (!pendingShotTicks.isEmpty() && preTicks - pendingShotTicks.get(0).longValue() > maxSpawnDelay()) {
        pendingShotTicks.remove(0);
    }
    if (seenFireballs.size() > 512) {
        seenFireballs.clear();
    }
    Vec3 me = player.getPosition();
    for (Entity entity : world.getEntities()) {
        if (entity == null || entity.type == null || entity.type.indexOf("Fireball") < 0) {
            continue;
        }
        if (!seenFireballs.add(Integer.valueOf(entity.entityId))) {
            continue;
        }
        Vec3 pos = entity.getPosition();
        if (pendingShotTicks.isEmpty() || pos == null || me == null || pos.distanceTo(me) > 6.0) {
            continue;
        }
        long delay = preTicks - pendingShotTicks.remove(0).longValue();
        if (delay > maxSpawnDelay()) {
            continue;
        }
        lastSpawnDelay = delay;
        delaySamples.add(Double.valueOf(delay));
        if (delaySamples.size() > 7) {
            delaySamples.remove(0);
        }
        List<Double> sorted = new ArrayList<Double>(delaySamples);
        Collections.sort(sorted);
        measuredLatency = Math.max(0.0, sorted.get(sorted.size() / 2).doubleValue() - SPAWN_DELAY_BASE);
        config.set("ap_spawndelay", String.valueOf(sorted.get(sorted.size() / 2).doubleValue()));
    }
}

// Raven .ping: a slash-only command the server answers with "Unknown command"
void pingTick() {
    long now = client.time();
    if (pingSentAt > 0L) {
        if (now - pingSentAt > 3000L) {
            pingSentAt = 0L;
        }
        return;
    }
    if (now - lastPingAt < PING_INTERVAL_MS) {
        return;
    }
    lastPingAt = now;
    pingSentAt = now;
    int n = 4 + (int) (Math.random() * 3.0);
    String slashes = "";
    for (int i = 0; i < n; i++) {
        slashes += "/";
    }
    client.chat(slashes);
}

boolean onChat(String message, byte type) {
    if (pingSentAt <= 0L || message == null || util.strip(message).indexOf("Unknown command") != 0) {
        return true;
    }
    pingMs = Math.max(client.time() - pingSentAt - 20L, 0L);
    pingSentAt = 0L;
    if (modules.getButton(getScriptName(), "Messages")) {
        client.print(util.color("&8\u00BB &7ping &f" + (int) pingMs + "ms &8(lead " + util.round(latencyTicks(), 1) + "t)"));
    }
    return false;
}

// longest throw -> fireball delay we accept: real delays are ~ping/50 + 2 ticks
long maxSpawnDelay() {
    return pingMs < 0.0 ? MAX_SPAWN_DELAY : Math.max(MAX_SPAWN_DELAY, (long) (pingMs / 50.0) + 6L);
}

// where our eye was recently, and when we last held an ender pearl
void trackOwnThrows(Entity player) {
    Vec3 feet = player.getPosition();
    if (feet == null) {
        return;
    }
    recentEyes.add(feet.offset(0.0, player.getEyeHeight(), 0.0));
    while (recentEyes.size() > ownPearlWindow()) {
        recentEyes.remove(0);
    }
    ItemStack held = readStack(inventory.getSlot());
    if (held != null && held.name != null && held.name.toLowerCase().indexOf("ender_pearl") >= 0) {
        heldPearlTick = preTicks;
    }
}

int ownPearlWindow() {
    return OWN_PEARL_TICKS + (pingMs < 0.0 ? 0 : (int) (pingMs / 50.0));
}

// decided once per pearl, where it first shows up (the spawn packet position)
boolean isOwnPearl(Entity pearl, Vec3 pos) {
    Integer id = Integer.valueOf(pearl.entityId);
    if (checkedPearls.add(id)) {
        if (checkedPearls.size() > 512) {
            checkedPearls.clear();
            ownPearls.clear();
            checkedPearls.add(id);
        }
        if (preTicks - heldPearlTick <= ownPearlWindow()) {
            for (Vec3 eye : recentEyes) {
                if (eye.distanceTo(pos) < OWN_PEARL_RADIUS) {
                    ownPearls.add(id);
                    break;
                }
            }
        }
    }
    return ownPearls.contains(id);
}

double spawnLagValue() {
    if (spawnLag < 0.0) {
        spawnLag = 1.0;
        try {
            String s = config.get("ap_spawnlag");
            if (s != null) {
                spawnLag = Double.parseDouble(s.trim());
            }
        } catch (Exception ignored) {
            spawnLag = 1.0;
        }
    }
    return spawnLag;
}

// At a fresh pearl's first position update: how far the view jumps up beyond a pure time shift.
void learnSpawnLag(Entity pearl) {
    Vec3 step = motionOf(pearl);
    if (step == null) {
        return;
    }
    Vec3 prev = prevPearlStep;
    prevPearlStep = step;
    // a new pearl's lastTickPos is (0,0,0) until its first client tick
    if (prev == null || pearlCorrected || prev.x * prev.x + prev.y * prev.y + prev.z * prev.z > 25.0) {
        return;
    }
    double ex = prev.x * PEARL_DRAG;
    double ey = prev.y * PEARL_DRAG - PEARL_GRAVITY;
    double ez = prev.z * PEARL_DRAG;
    double dx = step.x - ex;
    double dy = step.y - ey;
    double dz = step.z - ez;
    if (dx * dx + dy * dy + dz * dz < 0.01) {
        pearlGoodSteps++;
        return;
    }
    if (pearlGoodSteps < 2) {
        // still settling (a new pearl's first steps are bogus): not a position update
        pearlGoodSteps = 0;
        return;
    }
    pearlCorrected = true;
    double h = Math.sqrt(ex * ex + ez * ez);
    if (pearlTicks > 15 || h < 0.3) {
        return;
    }
    double shift = (dx * ex + dz * ez) / (h * h); // ticks the view jumped forward
    double drift = dy - shift * (ey * PEARL_DRAG - PEARL_GRAVITY);
    spawnLag = spawnLagValue() * 0.6 + (drift > 0.12 ? 0.4 : 0.0);
    config.set("ap_spawnlag", String.valueOf(util.round(spawnLag, 3)));
}

double latencyTicks() {
    double manual = modules.getSlider(getScriptName(), "Latency");
    if (manual > 0.0) {
        return Math.min(manual / 50.0, 20.0);
    }
    if (measuredLatency < 0.0) {
        try {
            String s = config.get("ap_spawndelay");
            if (s != null) {
                double stored = Double.parseDouble(s.trim());
                measuredLatency = stored > maxSpawnDelay() || stored < 0.0 ? -1.0 : Math.max(0.0, stored - SPAWN_DELAY_BASE);
            }
        } catch (Exception ignored) {
            measuredLatency = -1.0;
        }
    }
    if (measuredLatency >= 0.0 && pingMs >= 0.0 && Math.abs(measuredLatency + SPAWN_DELAY_BASE - (pingMs / 50.0 + 2.0)) > 3.0) {
        // ping changed a lot since those fireballs: forget them
        delaySamples.clear();
        measuredLatency = -1.0;
        config.set("ap_spawndelay", "-1");
    }
    if (measuredLatency >= 0.0) {
        return Math.min(measuredLatency, 20.0);
    }
    if (pingMs >= 0.0) {
        return Math.min(pingMs / 50.0 + 0.5, 20.0);
    }
    // B4 u20 port: client.getUser() is the Raven account name in B4, so use the player's own name for the tab list.
    Entity self = client.getPlayer();
    String user = self == null ? null : self.getName();
    if (user == null) {
        return 0.0;
    }
    for (NetworkPlayer player : world.getNetworkPlayers()) {
        if (player == null || !user.equals(player.getName())) {
            continue;
        }
        double ticks = player.getPing() / 50.0;
        return Math.max(SPAWN_DELAY_BASE, Math.min(ticks, 12.0));
    }
    return SPAWN_DELAY_BASE;
}

List<Vec3> predictPearlPath(Vec3 origin, Vec3 motion, int maxTicks) {
    List<Vec3> path = new ArrayList<Vec3>();
    double x = origin.x;
    double y = origin.y;
    double z = origin.z;
    double motionX = motion.x;
    double motionY = motion.y;
    double motionZ = motion.z;

    for (int tick = 0; tick < maxTicks; tick++) {
        x += motionX;
        y += motionY;
        z += motionZ;
        if (!isPassable(x, y, z)) {
            break;
        }
        path.add(new Vec3(x, y, z));
        motionX *= PEARL_DRAG;
        motionY *= PEARL_DRAG;
        motionZ *= PEARL_DRAG;
        motionY -= PEARL_GRAVITY;
    }
    return path;
}

List<Vec3> simulateFlight(Vec3 spawn, float yaw, float pitch, int maxTicks, double launchSpeed, double acceleration, double drag, double gravity) {
    List<Vec3> path = new ArrayList<Vec3>();
    double yawRad = Math.toRadians(yaw);
    double pitchRad = Math.toRadians(pitch);
    double dirX = -Math.sin(yawRad) * Math.cos(pitchRad);
    double dirY = -Math.sin(pitchRad);
    double dirZ = Math.cos(yawRad) * Math.cos(pitchRad);

    double x = spawn.x;
    double y = spawn.y;
    double z = spawn.z;
    double motionX = dirX * launchSpeed;
    double motionY = dirY * launchSpeed;
    double motionZ = dirZ * launchSpeed;
    path.add(new Vec3(x, y, z));

    for (int tick = 0; tick < maxTicks; tick++) {
        x += motionX;
        y += motionY;
        z += motionZ;
        motionX += dirX * acceleration;
        motionY += dirY * acceleration;
        motionZ += dirZ * acceleration;
        motionX *= drag;
        motionY *= drag;
        motionZ *= drag;
        motionY -= gravity;
        path.add(new Vec3(x, y, z));
    }
    return path;
}

float flightPitch(Vec3 spawn, float yaw, Vec3 target, int maxTicks, double launchSpeed, double acceleration, double drag, double gravity) {
    if (gravity <= 0.0001) {
        double horizontal = horizontalDistance(spawn, target);
        double deltaY = target.y - spawn.y;
        return (float) (-Math.toDegrees(Math.atan2(deltaY, horizontal)));
    }
    return solvePitch(spawn, yaw, target, maxTicks, launchSpeed, acceleration, drag, gravity);
}

float solvePitch(Vec3 spawn, float yaw, Vec3 target, int maxTicks, double launchSpeed, double acceleration, double drag, double gravity) {
    double horizontal = horizontalDistance(spawn, target);
    double low = -89.0;
    double high = 89.0;
    for (int iteration = 0; iteration < PITCH_ITERATIONS; iteration++) {
        double middle = (low + high) / 2.0;
        double height = heightAtHorizontal(spawn, yaw, middle, horizontal, maxTicks, launchSpeed, acceleration, drag, gravity);
        if (height < target.y) {
            high = middle;
        }
        else {
            low = middle;
        }
    }
    return (float) ((low + high) / 2.0);
}

double heightAtHorizontal(Vec3 spawn, float yaw, double pitch, double horizontal, int maxTicks, double launchSpeed, double acceleration, double drag, double gravity) {
    List<Vec3> path = simulateFlight(spawn, yaw, (float) pitch, maxTicks, launchSpeed, acceleration, drag, gravity);
    if (path.size() < 2) {
        return Double.NaN;
    }

    for (int index = 1; index < path.size(); index++) {
        Vec3 previous = path.get(index - 1);
        Vec3 current = path.get(index);
        double previousDistance = horizontalDistance(spawn, previous);
        double currentDistance = horizontalDistance(spawn, current);
        if (previousDistance >= horizontal) {
            return previous.y;
        }
        if (currentDistance >= horizontal) {
            double span = currentDistance - previousDistance;
            if (span <= 0.0) {
                return current.y;
            }
            double fraction = (horizontal - previousDistance) / span;
            return previous.y + (current.y - previous.y) * fraction;
        }
    }
    return Double.NaN;
}

double horizontalDistance(Vec3 from, Vec3 to) {
    double deltaX = to.x - from.x;
    double deltaZ = to.z - from.z;
    return Math.sqrt(deltaX * deltaX + deltaZ * deltaZ);
}

double timeAlignedMiss(List<Vec3> firePath, Vec3 spawn, List<Vec3> pearlPath, Vec3 pearlOrigin, double offset) {
    int steps = pearlPath.size() * SUB_STEPS;
    double best = Double.MAX_VALUE;
    for (int step = 1; step <= steps; step++) {
        double tick = (double) step / (double) SUB_STEPS;
        double flightTick = tick - offset;
        if (flightTick < 1.0 || flightTick > firePath.size() - 1) {
            continue;
        }
        Vec3 fire = pathPoint(firePath, spawn, flightTick);
        Vec3 pearl = pathPoint(pearlPath, pearlOrigin, tick);
        if (fire == null || pearl == null) {
            continue;
        }
        double distance = fire.distanceTo(pearl);
        if (distance < best) {
            best = distance;
        }
        if (best < 0.15) {
            return best;
        }
    }
    return best;
}

Vec3 pathPoint(List<Vec3> path, Vec3 origin, double tick) {
    if (tick <= 0.0 || path.isEmpty()) {
        return origin;
    }
    int lower = (int) Math.floor(tick);
    double fraction = tick - lower;
    if (lower >= path.size()) {
        return path.get(path.size() - 1);
    }
    Vec3 from = lower <= 0 ? origin : path.get(lower - 1);
    Vec3 to = path.get(lower);
    return from.offset((to.x - from.x) * fraction, (to.y - from.y) * fraction, (to.z - from.z) * fraction);
}

float yawTowards(Vec3 from, Vec3 to) {
    double deltaX = to.x - from.x;
    double deltaZ = to.z - from.z;
    return (float) (Math.toDegrees(Math.atan2(deltaZ, deltaX)) - 90.0);
}

boolean isRayBlocked(Vec3 spawn, Vec3 target, float yaw, float pitch) {
    double distance = spawn.distanceTo(target);
    Object[] hit = client.raycastBlock(distance, yaw, pitch);
    if (hit == null || hit.length < 2) {
        return false;
    }
    Vec3 block = (Vec3) hit[0];
    Vec3 offset = (Vec3) hit[1];
    if (block == null || offset == null) {
        return false;
    }
    Vec3 hitPoint = block.offset(offset.x, offset.y, offset.z);
    return spawn.distanceTo(hitPoint) < distance - 0.3;
}

boolean isPassable(double x, double y, double z) {
    Block block = world.getBlockAt((int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z));
    if (block == null || block.name == null) {
        return true;
    }
    String name = block.name;
    return "air".equals(name)
            || "water".equals(name)
            || "flowing_water".equals(name)
            || "lava".equals(name)
            || "flowing_lava".equals(name)
            || "fire".equals(name)
            || "tallgrass".equals(name)
            || "double_plant".equals(name)
            || "yellow_flower".equals(name)
            || "red_flower".equals(name)
            || "reeds".equals(name)
            || "deadbush".equals(name)
            || "snow_layer".equals(name)
            || "vine".equals(name);
}

// B4 u20 port: Entity has no getMotion(); use the movement over the last tick.
Vec3 motionOf(Entity entity) {
    Vec3 position = entity.getPosition();
    Vec3 last = entity.getLastPosition();
    if (position == null || last == null) {
        return null;
    }
    return new Vec3(position.x - last.x, position.y - last.y, position.z - last.z);
}

// B4 u20 port: a pearl's current motion is last tick's movement after one tick of drag and gravity
// (the same PEARL_DRAG / PEARL_GRAVITY that predictPearlPath uses).
Vec3 pearlMotionOf(Entity entity) {
    Vec3 moved = motionOf(entity);
    if (moved == null) {
        return null;
    }
    return new Vec3(moved.x * PEARL_DRAG, moved.y * PEARL_DRAG - PEARL_GRAVITY, moved.z * PEARL_DRAG);
}
