// BedEffect — Yuri-style bed-break visuals for Raven B4 / OpenB4.
// This is a Raven script, NOT Yuri's Forge module. No imports or raw Minecraft classes.
// The burst triggers from outgoing digging packets (client-side prediction),
// not from the server confirming a bed was destroyed.

int MAX_BED_PARTICLES = 200;
int MAX_RAINBOWS = 5;
int BED_HEART_SEGMENTS = 20;
int DOT_SEGMENTS = 8;
int DOT_FILL_SEGMENTS = 6;
int RAINBOW_SEGMENTS = 30;
double TWO_PI = Math.PI * 2.0;
double RAINBOW_SIZE = 3.0;
double RAINBOW_BAND_WIDTH = 0.15;
boolean RAINBOW_GLOW = true;
Random random = new Random();

// === BED BURST STATE ===
double[] bedParticleX = new double[200];
double[] bedParticleY = new double[200];
double[] bedParticleZ = new double[200];
double[] bedParticleVX = new double[200];
double[] bedParticleVY = new double[200];
double[] bedParticleVZ = new double[200];
float[] bedParticleScale = new float[200];
int[] bedParticleType = new int[200];
long[] bedParticleTime = new long[200];
boolean[] bedParticleActive = new boolean[200];
int activeBedParticleCount = 0;

// === RAINBOW STATE ===
double[] rainbowX = new double[5];
double[] rainbowY = new double[5];
double[] rainbowZ = new double[5];
float[] rainbowYaw = new float[5];
long[] rainbowTime = new long[5];
boolean[] rainbowActive = new boolean[5];
int activeRainbowCount = 0;

// === BED BREAK DETECTION ===
boolean diggingBed = false;
double bedX = 0;
double bedY = 0;
double bedZ = 0;

double[] bedHeartShapeX = new double[21];
double[] bedHeartShapeY = new double[21];
double[] dotCircleX = new double[9];
double[] dotCircleY = new double[9];
double[] dotFillX = new double[7];
double[] dotFillY = new double[7];
double[] starShapeX = new double[9];
double[] starShapeY = new double[9];
double[] rainbowArcCos = new double[31];
double[] rainbowArcSin = new double[31];

double[] rainbowRed =   {0.85, 0.60, 0.50, 0.50, 1.00, 1.00, 1.00};
double[] rainbowGreen = {0.50, 0.50, 0.75, 1.00, 0.90, 0.60, 0.40};
double[] rainbowBlue =  {1.00, 1.00, 1.00, 0.65, 0.50, 0.40, 0.50};

double[] bedParticleRed =   {1.00, 1.00, 1.00, 0.50, 0.50, 0.60, 0.85};
double[] bedParticleGreen = {0.40, 0.60, 0.90, 1.00, 0.75, 0.50, 0.50};
double[] bedParticleBlue =  {0.50, 0.40, 0.50, 0.65, 1.00, 1.00, 1.00};



void onLoad() {
    modules.registerDescription("Yuri-style rainbow + burst when a bed breaks");
    modules.registerButton("Bed Sound", true);
    modules.registerButton("Bed Burst", true);
    modules.registerSlider("Bed Burst Count", "", 20, 5, 40, 1);
    modules.registerSlider("Bed Burst Size", "", 0.20, 0.05, 0.6, 0.01);
    modules.registerSlider("Bed Burst Speed", "", 2.5, 0.5, 7.0, 0.1);
    modules.registerSlider("Bed Burst Lifetime", "ms", 1500, 500, 3000, 100);
    modules.registerButton("Rainbow", true);
    modules.registerSlider("Rainbow Line Width", "", 5.0, 1.0, 12.0, 0.5);
    modules.registerSlider("Rainbow Duration", "ms", 3000, 1000, 6000, 200);
    initializeGeometry();
}


void initializeGeometry() {
    for (int i = 0; i <= BED_HEART_SEGMENTS; i++) {
        double t = (double) i / BED_HEART_SEGMENTS * TWO_PI;
        double sinT = Math.sin(t);
        bedHeartShapeX[i] = 16.0 * sinT * sinT * sinT;
        bedHeartShapeY[i] = 13.0 * Math.cos(t)
            - 5.0 * Math.cos(2.0 * t)
            - 2.0 * Math.cos(3.0 * t)
            - Math.cos(4.0 * t);
    }

    for (int i = 0; i <= DOT_SEGMENTS; i++) {
        double angle = (double) i / DOT_SEGMENTS * TWO_PI;
        dotCircleX[i] = Math.cos(angle);
        dotCircleY[i] = Math.sin(angle);
    }

    for (int i = 0; i <= DOT_FILL_SEGMENTS; i++) {
        double angle = (double) i / DOT_FILL_SEGMENTS * TWO_PI;
        dotFillX[i] = Math.cos(angle);
        dotFillY[i] = Math.sin(angle);
    }

    for (int i = 0; i <= 8; i++) {
        double angle = i * Math.PI / 4.0 - Math.PI / 2.0;
        double radius = (i % 2 == 0) ? 12.0 : 5.0;
        starShapeX[i] = Math.cos(angle) * radius;
        starShapeY[i] = Math.sin(angle) * radius;
    }
}

void onEnable() {
    clearBedParticles();
    clearRainbows();
    diggingBed = false;
}

void onRenderWorld(float partialTicks) {
    if (activeBedParticleCount <= 0 && activeRainbowCount <= 0) return;
    Entity player = client.getPlayer();
    if (player == null) return;
    Vec3 camera = render.getPosition();
    if (camera == null) return;
    renderBedVisuals(camera, client.time());
}

void clearBedParticles() {
    for (int i = 0; i < MAX_BED_PARTICLES; i++) bedParticleActive[i] = false;
    activeBedParticleCount = 0;
}

void clearRainbows() {
    for (int i = 0; i < MAX_RAINBOWS; i++) rainbowActive[i] = false;
    activeRainbowCount = 0;
}

int findFreeBedParticleSlot() {
    for (int i = 0; i < MAX_BED_PARTICLES; i++) {
        if (!bedParticleActive[i]) return i;
    }

    long oldest = Long.MAX_VALUE;
    int oldestIndex = 0;
    for (int i = 0; i < MAX_BED_PARTICLES; i++) {
        if (bedParticleTime[i] < oldest) {
            oldest = bedParticleTime[i];
            oldestIndex = i;
        }
    }
    return oldestIndex;
}

int findFreeRainbowSlot() {
    for (int i = 0; i < MAX_RAINBOWS; i++) {
        if (!rainbowActive[i]) return i;
    }

    long oldest = Long.MAX_VALUE;
    int oldestIndex = 0;
    for (int i = 0; i < MAX_RAINBOWS; i++) {
        if (rainbowTime[i] < oldest) {
            oldest = rainbowTime[i];
            oldestIndex = i;
        }
    }
    return oldestIndex;
}

boolean onPacketSent(CPacket packet) {
    if (!(packet instanceof C07)) return true;

    C07 diggingPacket = (C07) packet;
    if (diggingPacket.status == null || diggingPacket.position == null) return true;

    String status = diggingPacket.status;

    if (status.equals("START_DESTROY_BLOCK")) {
        Block block = world.getBlockAt(diggingPacket.position);
        boolean isBed = block != null
            && block.name != null
            && block.name.toLowerCase().contains("bed");

        if (!isBed) {
            diggingBed = false;
            return true;
        }

        double x = diggingPacket.position.x + 0.5;
        double y = diggingPacket.position.y + 0.5;
        double z = diggingPacket.position.z + 0.5;

        if (client.isCreative()) {
            // Creative mode only sends START_DESTROY_BLOCK for instant breaks.
            diggingBed = false;
            spawnBedBreak(x, y, z);
        } else {
            diggingBed = true;
            bedX = x;
            bedY = y;
            bedZ = z;
        }
    } else if (status.equals("STOP_DESTROY_BLOCK")) {
        if (diggingBed) {
            spawnBedBreak(bedX, bedY, bedZ);
            diggingBed = false;
        }
    } else if (status.equals("ABORT_DESTROY_BLOCK")) {
        diggingBed = false;
    }

    return true;
}

void spawnBedBreak(double x, double y, double z) {
    long now = client.time();

    if (modules.getButton(getScriptName(), "Rainbow")) {
        int slot = findFreeRainbowSlot();
        boolean wasActive = rainbowActive[slot];

        rainbowX[slot] = x;
        rainbowY[slot] = y;
        rainbowZ[slot] = z;
        rainbowTime[slot] = now;
        rainbowActive[slot] = true;

        Entity player = client.getPlayer();
        if (player != null) {
            Vec3 playerPosition = player.getPosition();
            if (playerPosition != null) {
                rainbowYaw[slot] = (float) Math.toDegrees(
                    Math.atan2(playerPosition.x - x, playerPosition.z - z)
                );
            } else {
                rainbowYaw[slot] = 0;
            }
        } else {
            rainbowYaw[slot] = 0;
        }

        if (!wasActive) activeRainbowCount++;
    }

    if (modules.getButton(getScriptName(), "Bed Burst")) {
        double speed = modules.getSlider(getScriptName(), "Bed Burst Speed");
        double baseSize = modules.getSlider(getScriptName(), "Bed Burst Size");
        int count = (int) modules.getSlider(getScriptName(), "Bed Burst Count");

        for (int i = 0; i < count; i++) {
            int slot = findFreeBedParticleSlot();
            boolean wasActive = bedParticleActive[slot];

            bedParticleX[slot] = x;
            bedParticleY[slot] = y;
            bedParticleZ[slot] = z;

            double theta = random.nextDouble() * TWO_PI;
            double phi = random.nextDouble() * Math.PI * 0.67 - Math.PI / 6.0;
            double particleSpeed = (0.8 + random.nextDouble() * 1.2) * speed;
            double cosPhi = Math.cos(phi);

            bedParticleVX[slot] = cosPhi * Math.cos(theta) * particleSpeed;
            bedParticleVY[slot] = Math.sin(phi) * particleSpeed + 1.0;
            bedParticleVZ[slot] = cosPhi * Math.sin(theta) * particleSpeed;

            int typeRoll = random.nextInt(5);
            bedParticleType[slot] = typeRoll < 2 ? 0 : typeRoll - 1;
            bedParticleScale[slot] = (float) (baseSize * (0.6 + random.nextDouble() * 0.8));
            bedParticleTime[slot] = now;
            bedParticleActive[slot] = true;

            if (!wasActive) activeBedParticleCount++;
        }
    }

    if (modules.getButton(getScriptName(), "Bed Sound")) {
        client.playSound("random.orb", 1.0f, 1.5f);
        client.playSound("random.levelup", 0.5f, 2.0f);
    }
}

void renderBedVisuals(Vec3 camera, long now) {
    if (activeBedParticleCount <= 0 && activeRainbowCount <= 0) return;

    long bedLifetime = activeBedParticleCount > 0
        ? (long) modules.getSlider(getScriptName(), "Bed Burst Lifetime")
        : 0;
    long rainbowDuration = activeRainbowCount > 0
        ? (long) modules.getSlider(getScriptName(), "Rainbow Duration")
        : 0;
    float rainbowLineWidth = (float) modules.getSlider(getScriptName(), "Rainbow Line Width");

    gl.push();
    gl.texture2d(false);
    gl.depth(false);
    gl.depthMask(false);
    gl.blend(true);
    gl.lineSmooth(true);
    gl.cull(false);

    if (activeRainbowCount > 0) {
        renderRainbows(camera, now, rainbowDuration, rainbowLineWidth);
    }

    if (activeBedParticleCount > 0) {
        renderBedParticles(camera, now, bedLifetime, rainbowLineWidth);
    }

    gl.lineSmooth(false);
    gl.cull(true);
    gl.depth(true);
    gl.depthMask(true);
    gl.texture2d(true);
    gl.blend(false);
    gl.color(1, 1, 1, 1);
    gl.pop();
}

void renderRainbows(Vec3 camera, long now, long duration, float lineWidth) {
    for (int rainbow = 0; rainbow < MAX_RAINBOWS; rainbow++) {
        if (!rainbowActive[rainbow]) continue;

        long age = now - rainbowTime[rainbow];
        if (age > duration) {
            rainbowActive[rainbow] = false;
            activeRainbowCount--;
            continue;
        }

        double progress = (double) age / (double) duration;

        double alpha;
        if (progress < 0.15) alpha = progress / 0.15;
        else if (progress > 0.6) alpha = (1.0 - progress) / 0.4;
        else alpha = 1.0;

        double arcProgress = progress < 0.2
            ? Math.pow(progress / 0.2, 2.0)
            : 1.0;

        for (int segment = 0; segment <= RAINBOW_SEGMENTS; segment++) {
            double angle = (double) segment / RAINBOW_SEGMENTS * Math.PI * arcProgress;
            rainbowArcCos[segment] = Math.cos(angle);
            rainbowArcSin[segment] = Math.sin(angle);
        }

        double drawX = rainbowX[rainbow] - camera.x;
        double drawY = rainbowY[rainbow] - camera.y;
        double drawZ = rainbowZ[rainbow] - camera.z;

        gl.push();
        gl.translate(drawX, drawY, drawZ);
        gl.rotate(rainbowYaw[rainbow], 0, 1, 0);

        for (int band = 0; band < 7; band++) {
            double radius = RAINBOW_SIZE + (band - 3) * RAINBOW_BAND_WIDTH;
            if (radius < 0.1) continue;

            double red = rainbowRed[band];
            double green = rainbowGreen[band];
            double blue = rainbowBlue[band];

            if (RAINBOW_GLOW) {
                drawRainbowArc(radius, red, green, blue, alpha * 0.15, lineWidth + 3.0f);
                drawRainbowArc(radius, red, green, blue, alpha * 0.30, lineWidth + 1.5f);
            }
            drawRainbowArc(radius, red, green, blue, alpha * 0.85, lineWidth);
        }

        if (arcProgress > 0.5) {
            drawRainbowSparkles(now, arcProgress, alpha);
        }

        gl.pop();
    }
}

void drawRainbowArc(
    double radius,
    double red,
    double green,
    double blue,
    double alpha,
    float lineWidth
) {
    gl.lineWidth(lineWidth);
    gl.color(red, green, blue, alpha);
    gl.begin(3);
    for (int segment = 0; segment <= RAINBOW_SEGMENTS; segment++) {
        gl.vertex3(
            rainbowArcCos[segment] * radius,
            rainbowArcSin[segment] * radius,
            0
        );
    }
    gl.end();
}

void drawRainbowSparkles(long now, double arcProgress, double alpha) {
    double sparkleAlpha = alpha * 0.7;
    double sparkleSize = 0.15;
    double rotation = now * 0.003;
    double cosRotation = Math.cos(rotation);
    double sinRotation = Math.sin(rotation);

    gl.color(1.0, 1.0, 0.8, sparkleAlpha);

    for (int end = 0; end < 2; end++) {
        double endAngle = end == 0 ? 0.0 : Math.PI * arcProgress;
        double endX = Math.cos(endAngle) * RAINBOW_SIZE;
        double endY = Math.sin(endAngle) * RAINBOW_SIZE;

        drawSparkleRay(endX, endY, cosRotation, sinRotation, sparkleSize);
        drawSparkleRay(endX, endY, -sinRotation, cosRotation, sparkleSize);
        drawSparkleRay(endX, endY, -cosRotation, -sinRotation, sparkleSize);
        drawSparkleRay(endX, endY, sinRotation, -cosRotation, sparkleSize);
    }
}

void drawSparkleRay(double x, double y, double directionX, double directionY, double size) {
    gl.begin(3);
    gl.vertex3(x, y, 0);
    gl.vertex3(x + directionX * size, y + directionY * size, 0);
    gl.end();
}

void renderBedParticles(Vec3 camera, long now, long lifetime, float lineWidth) {
    gl.lineWidth(lineWidth);

    for (int i = 0; i < MAX_BED_PARTICLES; i++) {
        if (!bedParticleActive[i]) continue;

        long age = now - bedParticleTime[i];
        if (age > lifetime) {
            bedParticleActive[i] = false;
            activeBedParticleCount--;
            continue;
        }

        double progress = (double) age / (double) lifetime;
        double ageSeconds = age / 1000.0;

        double particleX = bedParticleX[i] + bedParticleVX[i] * ageSeconds;
        double particleY = bedParticleY[i] + bedParticleVY[i] * ageSeconds
            - 1.5 * ageSeconds * ageSeconds;
        double particleZ = bedParticleZ[i] + bedParticleVZ[i] * ageSeconds;

        particleX += Math.sin(age * 0.002 + i * 1.7) * 0.05;
        particleZ += Math.cos(age * 0.0015 + i * 2.3) * 0.05;

        double alpha;
        if (progress < 0.1) alpha = progress / 0.1;
        else if (progress > 0.7) alpha = (1.0 - progress) / 0.3;
        else alpha = 1.0;

        double scaleAnimation;
        if (progress < 0.1) scaleAnimation = progress / 0.1;
        else if (progress > 0.7) scaleAnimation = (1.0 - progress) / 0.3;
        else scaleAnimation = 1.0;

        double drawX = particleX - camera.x;
        double drawY = particleY - camera.y;
        double drawZ = particleZ - camera.z;

        int colorIndex = i % 7;
        double red = bedParticleRed[colorIndex];
        double green = bedParticleGreen[colorIndex];
        double blue = bedParticleBlue[colorIndex];

        double size = bedParticleScale[i] * scaleAnimation;
        double billboardYaw = Math.toDegrees(Math.atan2(drawX, drawZ));

        gl.push();
        gl.translate(drawX, drawY, drawZ);
        gl.rotate(billboardYaw, 0, 1, 0);
        gl.rotate(ageSeconds * 40.0 + i * 60.0, 0, 0, 1);

        int type = bedParticleType[i];
        if (type == 0) {
            drawBedHeart(size, alpha, red, green, blue);
        } else if (type == 1) {
            drawBedStar(size, alpha, red, green, blue);
        } else if (type == 2) {
            drawBedDot(size, alpha, red, green, blue);
        } else {
            drawBedDiamond(size, alpha, red, green, blue);
        }

        gl.pop();
    }
}

void drawBedHeart(double size, double baseAlpha, double red, double green, double blue) {
    double scale = size / 16.0;
    for (int layer = 2; layer >= 0; layer--) {
        double glowScale = scale * (1.0 + layer * 0.1);
        double layerAlpha = layer == 0
            ? baseAlpha * 0.9
            : baseAlpha * (0.25 / layer);

        gl.color(red, green, blue, layerAlpha);
        gl.begin(3);
        for (int i = 0; i <= BED_HEART_SEGMENTS; i++) {
            gl.vertex3(
                bedHeartShapeX[i] * glowScale,
                bedHeartShapeY[i] * glowScale,
                0
            );
        }
        gl.end();
    }
}

void drawBedStar(double size, double baseAlpha, double red, double green, double blue) {
    double scale = size / 16.0;
    for (int layer = 2; layer >= 0; layer--) {
        double glowScale = scale * (1.0 + layer * 0.1);
        double layerAlpha = layer == 0
            ? baseAlpha * 0.9
            : baseAlpha * (0.25 / layer);

        gl.color(red, green, blue, layerAlpha);
        gl.begin(3);
        for (int i = 0; i <= 8; i++) {
            gl.vertex3(starShapeX[i] * glowScale, starShapeY[i] * glowScale, 0);
        }
        gl.end();
    }
}

void drawBedDot(double size, double baseAlpha, double red, double green, double blue) {
    double scale = size / 2.0;
    for (int layer = 2; layer >= 0; layer--) {
        double glowScale = scale * (1.0 + layer * 0.15);
        double layerAlpha = layer == 0
            ? baseAlpha * 0.9
            : baseAlpha * (0.25 / layer);

        gl.color(red, green, blue, layerAlpha);
        gl.begin(6);
        gl.vertex3(0, 0, 0);
        for (int i = 0; i <= DOT_SEGMENTS; i++) {
            gl.vertex3(dotCircleX[i] * glowScale, dotCircleY[i] * glowScale, 0);
        }
        gl.end();
    }
}

void drawBedDiamond(double size, double baseAlpha, double red, double green, double blue) {
    double scale = size / 16.0;
    for (int layer = 2; layer >= 0; layer--) {
        double glowScale = scale * (1.0 + layer * 0.1);
        double layerAlpha = layer == 0
            ? baseAlpha * 0.9
            : baseAlpha * (0.25 / layer);

        gl.color(red, green, blue, layerAlpha);
        gl.begin(3);
        gl.vertex3(0, 14.0 * glowScale, 0);
        gl.vertex3(8.0 * glowScale, 0, 0);
        gl.vertex3(0, -14.0 * glowScale, 0);
        gl.vertex3(-8.0 * glowScale, 0, 0);
        gl.vertex3(0, 14.0 * glowScale, 0);
        gl.end();
    }
}
