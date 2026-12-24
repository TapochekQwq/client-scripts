// Tic-Tac-Toe - a Raven B4 script minigame
// Press U while looking at open space to place the board.
// Aim at a cell and middle click to place X, or press 1-9.

double startX = 0, startY = 0, startZ = 0;
boolean isSpawned = false;

double dirX = 0, dirZ = 1;
double perpX = 1, perpZ = 0;
double boardDist = 4.5;

final double CELL = 0.7;
final double BOARD_SIZE = CELL * 3.0;
final double BOARD_CY = 2.05;

int[] board = new int[9];
int turn = 1;
int selectedIndex = 4;
int lastMoveIndex = -1;

final int TT_PLAY = 0;
final int TT_OVER = 1;
int gameState = TT_PLAY;
boolean matchOver = false;
boolean showNumbers = true;

int roundNumber = 1;
int roundWinner = 0;
int playerWins = 0;
int botWins = 0;
int drawCount = 0;
int firstTo = 3;

int botDelay = 0;
boolean wasMiddleDown = false;
boolean silent = false;

String botLevel = "normal";
String banner = "";
int bannerColor = 0xFFFFFF;
long bannerUntil = 0;

int[] winLine = new int[3];
int winLineCount = 0;

long[] placedAt = new long[9];
double[][] sparks = new double[70][9];

void onLoad() {
    modules.registerSlider("Mode", "", 2, new String[]{"Bot", "Host", "Guest"});
    modules.registerSlider("Spawn Key", "", 0, new String[]{"U", "I", "O", "M", "T"});
    modules.registerSlider("Board Distance", " blocks", 4.5, 3.5, 6.0, 0.5);
    modules.registerSlider("Bot Level", "", 1, new String[]{"light", "normal", "high"});
    modules.registerSlider("Cell Numbers", "", 0, new String[]{"On", "Off"});
}

void onEnable() {
    if (myID == -1) myID = util.randomInt(100000, 999999);
    isSpawned = false;
}

void onDisable() {
    netLeave();
    isSpawned = false;
}

void onKey(String keyName, int keyCode, boolean state, boolean inGui) {
    if (!state || inGui) return;

    String spawnKey = modules.getSliderString(getScriptName(), "Spawn Key");
    if (keyName.equalsIgnoreCase(spawnKey)) {
        if (isSpawned) {
            netLeave();
            isSpawned = false;
            client.print(util.color("&7[&bTICTAC&7] &fBoard packed up."));
        } else {
            if (netModeIs("Guest")) netAskHost();
            else spawnBoard();
        }
        return;
    }

    if (gameState == TT_OVER && keyName.equalsIgnoreCase("R")) {
        userRestart();
        return;
    }

    if (!isSpawned || gameState != TT_PLAY || turn != 1 || botDelay > 0) return;
    if (keyName.length() == 1 && keyName.charAt(0) >= '1' && keyName.charAt(0) <= '9') {
        selectedIndex = keyName.charAt(0) - '1';
        tryPlace(selectedIndex);
    }
}

boolean onMouse(int button, boolean state, int mouseX, int mouseY) {
    return true;
}

void spawnBoard() {
    Entity player = client.getPlayer();
    if (player == null) return;

    boardDist = modules.getSlider(getScriptName(), "Board Distance");
    showNumbers = modules.getSliderString(getScriptName(), "Cell Numbers").equals("On");

    double yaw = Math.toRadians(render.getRotations()[0]);
    double fx = -Math.sin(yaw);
    double fz = Math.cos(yaw);
    if (Math.abs(fx) > Math.abs(fz)) {
        dirX = fx >= 0 ? 1 : -1;
        dirZ = 0;
    } else {
        dirZ = fz >= 0 ? 1 : -1;
        dirX = 0;
    }
    perpX = dirZ;
    perpZ = -dirX;

    Vec3 pos = player.getPosition();
    double ox = Math.floor(pos.x);
    double oz = Math.floor(pos.z);
    double oy = Math.floor(pos.y);

    if (!checkSpace(ox, oy, oz)) {
        client.print(util.color("&7[&bTICTAC&7] &cNot enough clear space for the board."));
        return;
    }

    startX = ox;
    startY = oy;
    startZ = oz;
    isSpawned = true;
    netBeginSpawn();
    resetMatch();
    netAfterSpawn(boardDist);

    client.print(util.color("&8&m--------------------------------"));
    client.print(util.color("&b&lTIC TAC TOE &7- " + (netRole == 0 ? "you vs the bot" : "multiplayer")));
    client.print(util.color("&7Aim at a cell &fthen middle click to place X"));
    client.print(util.color("&7Or press &b1-9 &7to place in that cell"));
    client.print(util.color("&7Press &b" + modules.getSliderString(getScriptName(), "Spawn Key") + " &7again to pack up."));
}

boolean checkSpace(double ox, double oy, double oz) {
    int blockers = 0;
    int samples = 0;

    for (double v = boardDist - 0.2; v <= boardDist + 0.5; v += 0.25) {
        for (double u = -1.5; u <= 1.5; u += 0.35) {
            for (double h = 0.0; h <= 3.2; h += 0.45) {
                int wx = (int) Math.floor(ox + u * perpX + v * dirX);
                int wz = (int) Math.floor(oz + u * perpZ + v * dirZ);
                Block b = world.getBlockAt(wx, (int) Math.floor(oy + h), wz);
                samples++;
                if (b != null && !isSoft(b.name)) blockers++;
            }
        }
    }

    for (double v = 1.0; v <= boardDist - 0.5; v += 0.5) {
        int wx = (int) Math.floor(ox + v * dirX);
        int wz = (int) Math.floor(oz + v * dirZ);
        for (double h = 0.7; h <= 2.8; h += 0.5) {
            Block b = world.getBlockAt(wx, (int) Math.floor(oy + h), wz);
            if (b != null && !isSoft(b.name)) blockers += 3;
        }
    }

    return samples > 0 && blockers <= samples * 0.12;
}

boolean isSoft(String name) {
    if (name == null) return true;
    return name.contains("air") || name.contains("tallgrass") || name.contains("flower")
        || name.contains("snow") || name.contains("carpet");
}

void resetMatch() {
    botLevel = modules.getSliderString(getScriptName(), "Bot Level");
    firstTo = 1;
    playerWins = 0;
    botWins = 0;
    drawCount = 0;
    roundNumber = 1;
    matchOver = false;
    startRound();
}

void startRound() {
    botLevel = modules.getSliderString(getScriptName(), "Bot Level");
    board = new int[9];
    placedAt = new long[9];
    winLineCount = 0;
    roundWinner = 0;
    lastMoveIndex = -1;
    selectedIndex = 4;
    gameState = TT_PLAY;
    matchOver = false;
    banner = "";
    bannerUntil = 0;
    sparks = new double[70][9];

    turn = netRole == 2 ? 2 : 1;
    botDelay = 0;
}

void onPreUpdate() {
    netFlush();
    netEvents();
    if (!isSpawned) return;
    Entity player = client.getPlayer();
    if (player == null) return;

    boolean guiOpen = !client.getScreen().equals("");
    updateSelection(player);

    boolean middleDown = keybinds.isMouseDown(2);
    if (!guiOpen && middleDown && !wasMiddleDown) {
        if (gameState == TT_OVER) {
            userRestart();
        } else if (gameState == TT_PLAY && turn == 1 && botDelay == 0) {
            tryPlace(selectedIndex);
        }
    }
    wasMiddleDown = middleDown;

    if (gameState == TT_PLAY && turn == 2) {
        if (netRole == 0) {
            if (botDelay > 0) botDelay--;
            else {
                int move = chooseBotMove(botLevel);
                if (move >= 0) placeMove(move, 2);
            }
        } else if (!netMoves.isEmpty()) {
            placeMove(netMoves.remove(0), 2);
        }
    }

    updateSparks();
}

void updateSelection(Entity player) {
    double yaw = Math.toRadians(render.getRotations()[0]);
    double pitch = Math.toRadians(render.getRotations()[1]);
    double dx = -Math.sin(yaw) * Math.cos(pitch);
    double dy = -Math.sin(pitch);
    double dz = Math.cos(yaw) * Math.cos(pitch);

    Vec3 eye = player.getPosition().offset(0, player.getEyeHeight(), 0);
    double cx = startX + dirX * boardDist;
    double cz = startZ + dirZ * boardDist;
    double eyeV = (eye.x - startX) * dirX + (eye.z - startZ) * dirZ;
    double forward = dx * dirX + dz * dirZ;
    if (forward <= 0.05 || eyeV >= boardDist - 0.15) return;

    double eyeU = (eye.x - cx) * perpX + (eye.z - cz) * perpZ;
    double t = (boardDist - eyeV) / forward;
    if (t <= 0 || t > 20) return;

    double u = eyeU + (dx * perpX + dz * perpZ) * t;
    double y = eye.y + dy * t - (startY + BOARD_CY);
    if (Math.abs(u) > BOARD_SIZE * 0.5 + 0.35 || Math.abs(y) > BOARD_SIZE * 0.5 + 0.35) return;

    int col = (int) Math.floor((u + BOARD_SIZE * 0.5) / CELL);
    int rowFromBottom = (int) Math.floor((y + BOARD_SIZE * 0.5) / CELL);
    if (col < 0) col = 0;
    if (col > 2) col = 2;
    if (rowFromBottom < 0) rowFromBottom = 0;
    if (rowFromBottom > 2) rowFromBottom = 2;
    selectedIndex = (2 - rowFromBottom) * 3 + col;
}

void tryPlace(int index) {
    if (gameState != TT_PLAY || turn != 1 || index < 0 || index > 8) return;
    if (board[index] != 0) {
        showBanner("CELL TAKEN", 0xFF6B6B);
        if (!silent) client.playSound("random.fizz", 0.4f, 1.6f);
        return;
    }
    if (netRole != 0) {
        if (peerID == -1) { showBanner("WAITING FOR OPPONENT", 0xFF6B6B); return; }
        netSend("MV", "" + index);
    }
    placeMove(index, 1);
}

void placeMove(int index, int player) {
    board[index] = player;
    placedAt[index] = silent ? 1L : client.time();
    lastMoveIndex = index;
    if (!silent) client.playSound("random.successful_hit", 0.55f, player == 1 ? 1.3f : 0.9f);

    int winner = winnerFor(player);
    if (winner != 0) {
        endRound(winner);
        return;
    }
    if (isFull()) {
        endRound(0);
        return;
    }

    turn = 3 - player;
    if (turn == 2) {
        botDelay = botLevel.equals("light") ? 22 : (botLevel.equals("high") ? 12 : 16);
    } else {
        botDelay = 0;
        if (selectedIndex < 0 || selectedIndex > 8 || board[selectedIndex] != 0) {
            selectedIndex = firstEmpty();
        }
    }
}

int firstEmpty() {
    if (board[4] == 0) return 4;
    for (int i = 0; i < 9; i++) {
        if (board[i] == 0) return i;
    }
    return 0;
}

int[][] LINES = {
    {0, 1, 2}, {3, 4, 5}, {6, 7, 8},
    {0, 3, 6}, {1, 4, 7}, {2, 5, 8},
    {0, 4, 8}, {2, 4, 6}
};

int winnerFor(int player) {
    for (int i = 0; i < LINES.length; i++) {
        int a = LINES[i][0], b = LINES[i][1], c = LINES[i][2];
        if (board[a] == player && board[b] == player && board[c] == player) return player;
    }
    return 0;
}

int winnerOfBoard() {
    int one = winnerFor(1);
    if (one != 0) return 1;
    return winnerFor(2);
}

boolean isFull() {
    for (int i = 0; i < 9; i++) {
        if (board[i] == 0) return false;
    }
    return true;
}

void collectWinLine(int player) {
    for (int i = 0; i < LINES.length; i++) {
        int a = LINES[i][0], b = LINES[i][1], c = LINES[i][2];
        if (board[a] == player && board[b] == player && board[c] == player) {
            winLine[0] = a;
            winLine[1] = b;
            winLine[2] = c;
            winLineCount = 3;
            return;
        }
    }
}

void endRound(int winner) {
    tally(winner);
    gameState = TT_OVER;
    roundWinner = winner;
    if (winner == 1) collectWinLine(1);
    else if (winner == 2) collectWinLine(2);
    else winLineCount = 0;

    if (!silent) {
        if (winner == 1) client.playSound("random.levelup", 1.0f, 1.1f);
        else if (winner == 2) client.playSound("random.pop", 0.8f, 0.75f);
        else client.playSound("random.orb", 0.8f, 0.9f);
    }
    spawnSparks(startX + dirX * boardDist, startY + BOARD_CY + 1.35, startZ + dirZ * boardDist,
        winner == 0 ? 30 : 60);
}

void showBanner(String text, int color) {
    banner = text;
    bannerColor = color;
    bannerUntil = silent ? 0 : client.time() + 2200;
}

int chooseBotMove(String level) {
    if (level.equals("light")) return randomMove();
    if (level.equals("normal")) {
        int win = winningMove(2);
        if (win >= 0) return win;
        int block = winningMove(1);
        if (block >= 0) return block;
        if (board[4] == 0) return 4;
        return randomMove();
    }
    return bestMove();
}

int randomMove() {
    int count = 0;
    for (int i = 0; i < 9; i++) if (board[i] == 0) count++;
    if (count == 0) return -1;
    int pick = (int)(Math.random() * count);
    for (int i = 0; i < 9; i++) {
        if (board[i] == 0) {
            if (pick == 0) return i;
            pick--;
        }
    }
    return -1;
}

int winningMove(int player) {
    for (int i = 0; i < 9; i++) {
        if (board[i] != 0) continue;
        board[i] = player;
        boolean win = winnerFor(player) != 0;
        board[i] = 0;
        if (win) return i;
    }
    return -1;
}

int bestMove() {
    int bestScore = -999;
    int bestCount = 0;
    int bestIndex = -1;
    for (int i = 0; i < 9; i++) {
        if (board[i] != 0) continue;
        board[i] = 2;
        int score = minimax(1, 1);
        board[i] = 0;
        if (score > bestScore) {
            bestScore = score;
            bestCount = 1;
            bestIndex = i;
        } else if (score == bestScore) {
            bestCount++;
            if (Math.random() < 1.0 / bestCount) bestIndex = i;
        }
    }
    return bestIndex;
}

int minimax(int player, int depth) {
    int winner = winnerOfBoard();
    if (winner == 2) return 10 - depth;
    if (winner == 1) return depth - 10;
    if (isFull()) return 0;

    if (player == 2) {
        int best = -999;
        for (int i = 0; i < 9; i++) {
            if (board[i] != 0) continue;
            board[i] = 2;
            int score = minimax(1, depth + 1);
            board[i] = 0;
            if (score > best) best = score;
        }
        return best;
    } else {
        int best = 999;
        for (int i = 0; i < 9; i++) {
            if (board[i] != 0) continue;
            board[i] = 1;
            int score = minimax(2, depth + 1);
            board[i] = 0;
            if (score < best) best = score;
        }
        return best;
    }
}

void spawnSparks(double cx, double cy, double cz, int count) {
    int spawned = 0;
    for (int i = 0; i < sparks.length && spawned < count; i++) {
        if (sparks[i][0] == 1) continue;
        sparks[i][0] = 1;
        sparks[i][1] = cx + (Math.random() - 0.5) * 2.0;
        sparks[i][2] = cy;
        sparks[i][3] = cz;
        sparks[i][4] = (Math.random() - 0.5) * 0.10;
        sparks[i][5] = 0.05 + Math.random() * 0.12;
        sparks[i][6] = (Math.random() - 0.5) * 0.08;
        sparks[i][7] = 0;
        sparks[i][8] = 24 + Math.random() * 22;
        spawned++;
    }
}

void updateSparks() {
    for (int i = 0; i < sparks.length; i++) {
        if (sparks[i][0] == 0) continue;
        sparks[i][1] += sparks[i][4];
        sparks[i][2] += sparks[i][5];
        sparks[i][3] += sparks[i][6];
        sparks[i][5] -= 0.011;
        sparks[i][7]++;
        if (sparks[i][7] >= sparks[i][8]) sparks[i][0] = 0;
    }
}

void onRenderWorld(float partialTicks) {
    if (!isSpawned) return;
    if (client.getPlayer() == null) return;

    gl.push();
    gl.enable(3042);
    gl.blend(true);
    gl.enable(2929);
    gl.disable(2884);
    gl.texture2d(false);
    gl.disableItemLighting();

    Vec3 cam = render.getPosition();
    gl.translate(-cam.x, -cam.y, -cam.z);

    drawBoard();
    drawPieces();
    drawSelection();
    drawWinLine();
    drawSparks(partialTicks);

    gl.enable(2884);
    gl.texture2d(true);
    gl.enableItemLighting(false);
    gl.pop();
}

double boardWorldX(double u, double vOff) {
    return startX + dirX * (boardDist + vOff) + perpX * u;
}

double boardWorldZ(double u, double vOff) {
    return startZ + dirZ * (boardDist + vOff) + perpZ * u;
}

double cellU(int index) {
    int col = index % 3;
    return (col - 1) * CELL;
}

double cellY(int index) {
    int row = index / 3;
    return (1 - row) * CELL;
}

void drawBoard() {
    drawBoardBox(-1.32, 0.06, 1.32, 0.18, -1.35, 1.35, 95, 55, 30, 255);
    drawBoardBox(-1.28, 0.02, 1.28, 0.06, 1.28, 1.35, 215, 165, 95, 255);
    drawBoardBox(-1.28, 0.02, 1.28, 0.06, -1.35, -1.28, 215, 165, 95, 255);
    drawBoardBox(-1.35, 0.02, -1.28, 0.06, -1.28, 1.28, 215, 165, 95, 255);
    drawBoardBox(1.28, 0.02, 1.35, 0.06, -1.28, 1.28, 215, 165, 95, 255);

    drawBoardBox(-0.82, 0.18, -0.68, 0.27, -2.05, -1.05, 75, 48, 28, 255);
    drawBoardBox(0.68, 0.18, 0.82, 0.27, -2.05, -1.05, 75, 48, 28, 255);
    drawBoardBox(-0.95, 0.18, 0.95, 0.30, -2.05, -1.97, 65, 42, 25, 255);

    drawBoardQuad(-1.05, -1.05, 1.05, 1.05, 0.0, 20, 100, 50, 255);

    for (int index = 0; index < 9; index++) {
        double u = cellU(index);
        double y = cellY(index);
        int tone = (index + index / 3) % 2 == 0 ? 0 : 4;
        drawBoardQuad(u - 0.305, y - 0.305, u + 0.305, y + 0.305, -0.008,
            24 + tone, 105 + tone, 56 + tone, 255);
        if (showNumbers) drawBoardNumber(index + 1, u - 0.235, y + 0.235, 0.015);
    }

    for (int i = -1; i <= 1; i += 2) {
        drawBoardQuad(i * CELL * 0.5 - 0.026, -1.05, i * CELL * 0.5 + 0.026, 1.05, -0.018,
            225, 215, 185, 225);
        drawBoardQuad(-1.05, i * CELL * 0.5 - 0.026, 1.05, i * CELL * 0.5 + 0.026, -0.018,
            225, 215, 185, 225);
    }
    drawBoardQuad(-1.05, -1.05, 1.05, -0.99, -0.02, 240, 230, 200, 240);
    drawBoardQuad(-1.05, 0.99, 1.05, 1.05, -0.02, 240, 230, 200, 240);
    drawBoardQuad(-1.05, -1.05, -0.99, 1.05, -0.02, 240, 230, 200, 240);
    drawBoardQuad(0.99, -1.05, 1.05, 1.05, -0.02, 240, 230, 200, 240);
}

void drawPieces() {
    long now = client.time();
    for (int index = 0; index < 9; index++) {
        if (board[index] == 0) continue;
        double scale = 1.0;
        if (placedAt[index] > 0) {
            double t = (now - placedAt[index]) / 180.0;
            if (t < 1.0) {
                if (t < 0) t = 0;
                scale = 0.55 + 0.45 * t;
            }
        }
        if (board[index] == 1) drawX(index, scale);
        else drawO(index, scale);
    }
}

void drawX(int index, double scale) {
    double u = cellU(index);
    double y = cellY(index);
    double h = 0.205 * scale;
    double w = 0.095 * scale;
    double front = -0.115;
    double back = -0.055;

    drawBoardBar(u - h, y - h, u + h, y + h, w, front, back, 220, 75, 55);
    drawBoardBar(u - h, y + h, u + h, y - h, w, front, back, 220, 75, 55);
    drawBoardBar(u - h * 0.82, y - h * 0.82, u + h * 0.82, y + h * 0.82, w * 0.28,
        front - 0.006, front - 0.002, 220, 250, 255);
    drawBoardBar(u - h * 0.82, y + h * 0.82, u + h * 0.82, y - h * 0.82, w * 0.28,
        front - 0.006, front - 0.002, 220, 250, 255);
}

void drawO(int index, double scale) {
    double u = cellU(index);
    double y = cellY(index);
    double inner = 0.155 * scale;
    double outer = 0.250 * scale;
    drawBoardTorus3D(u, y, inner, outer, -0.115, -0.055, 70, 120, 225);
    drawBoardRing(u, y, -0.121, outer - 0.045, outer - 0.024, 255, 232, 160, 150, 24);
}

void drawSelection() {
    if (gameState == TT_PLAY && turn == 1) {
        double u = cellU(selectedIndex);
        double y = cellY(selectedIndex);
        boolean taken = board[selectedIndex] != 0;
        double pulse = 0.65 + 0.35 * Math.sin(client.time() / 150.0);
        int cr = taken ? 255 : 255;
        int cg = taken ? 90 : 215;
        int cb = taken ? 90 : 90;
        int alpha = (int)(70 + 90 * pulse);

        drawBoardQuad(u - 0.30, y - 0.30, u + 0.30, y + 0.30, -0.026, cr, cg, cb, 24);
        drawBoardQuad(u - 0.31, y + 0.29, u + 0.31, y + 0.31, -0.030, cr, cg, cb, alpha);
        drawBoardQuad(u - 0.31, y - 0.31, u + 0.31, y - 0.29, -0.030, cr, cg, cb, alpha);
        drawBoardQuad(u - 0.31, y - 0.31, u - 0.29, y + 0.31, -0.030, cr, cg, cb, alpha);
        drawBoardQuad(u + 0.29, y - 0.31, u + 0.31, y + 0.31, -0.030, cr, cg, cb, alpha);
    }

    if (lastMoveIndex >= 0 && board[lastMoveIndex] != 0) {
        drawBoardFlatCircle(cellU(lastMoveIndex) + 0.265, cellY(lastMoveIndex) + 0.265,
            -0.14, 0.024, 250, 245, 210, 170, 10);
    }
}

void drawWinLine() {
    if (winLineCount < 3) return;
    gl.depthMask(false);
    gl.disable(2929);
    gl.lineWidth(6.0f);
    gl.color(255, 221, 96, 235);
    gl.begin(3);
    for (int i = 0; i < 2; i++) {
        int a = winLine[i];
        int b = winLine[i + 1];
        gl.vertex3(boardWorldX(cellU(a), -0.18), startY + BOARD_CY + cellY(a),
            boardWorldZ(cellU(a), -0.18));
        gl.vertex3(boardWorldX(cellU(b), -0.18), startY + BOARD_CY + cellY(b),
            boardWorldZ(cellU(b), -0.18));
    }
    gl.end();
    gl.enable(2929);
    gl.depthMask(true);

    for (int i = 0; i < 3; i++) {
        int index = winLine[i];
        drawBoardRing(cellU(index), cellY(index), -0.19, 0.29, 0.335, 255, 225, 100, 190, 26);
    }
}

void drawBoardBar(double ax, double ay, double bx, double by, double width,
                  double vFront, double vBack, int r, int g, int b) {
    double dx = bx - ax;
    double dy = by - ay;
    double len = Math.sqrt(dx * dx + dy * dy);
    if (len < 0.0001) return;
    double nx = -dy / len * width * 0.5;
    double ny = dx / len * width * 0.5;

    double p0u = ax + nx, p0y = ay + ny;
    double p1u = ax - nx, p1y = ay - ny;
    double p2u = bx - nx, p2y = by - ny;
    double p3u = bx + nx, p3y = by + ny;

    drawBoardQuad4(p0u, p0y, p1u, p1y, p2u, p2y, p3u, p3y, vFront, r, g, b, 255);
    drawBoardQuad4(p0u, p0y, p1u, p1y, p2u, p2y, p3u, p3y, vBack,
        clamp255(r * 0.45), clamp255(g * 0.45), clamp255(b * 0.45), 255);

    gl.color(clamp255(r * 0.70), clamp255(g * 0.70), clamp255(b * 0.70), 255);
    gl.begin(7);
    gl.vertex3(boardWorldX(p0u, vFront), startY + BOARD_CY + p0y, boardWorldZ(p0u, vFront));
    gl.vertex3(boardWorldX(p3u, vFront), startY + BOARD_CY + p3y, boardWorldZ(p3u, vFront));
    gl.vertex3(boardWorldX(p3u, vBack), startY + BOARD_CY + p3y, boardWorldZ(p3u, vBack));
    gl.vertex3(boardWorldX(p0u, vBack), startY + BOARD_CY + p0y, boardWorldZ(p0u, vBack));
    gl.end();
    gl.color(clamp255(r * 0.55), clamp255(g * 0.55), clamp255(b * 0.55), 255);
    gl.begin(7);
    gl.vertex3(boardWorldX(p1u, vFront), startY + BOARD_CY + p1y, boardWorldZ(p1u, vFront));
    gl.vertex3(boardWorldX(p2u, vFront), startY + BOARD_CY + p2y, boardWorldZ(p2u, vFront));
    gl.vertex3(boardWorldX(p2u, vBack), startY + BOARD_CY + p2y, boardWorldZ(p2u, vBack));
    gl.vertex3(boardWorldX(p1u, vBack), startY + BOARD_CY + p1y, boardWorldZ(p1u, vBack));
    gl.end();
}

void drawBoardTorus3D(double u, double y, double inner, double outer,
                      double vFront, double vBack, int r, int g, int b) {
    drawBoardRing(u, y, vFront, inner, outer, r, g, b, 255, 28);
    drawBoardRing(u, y, vBack, inner, outer,
        clamp255(r * 0.42), clamp255(g * 0.42), clamp255(b * 0.42), 255, 28);

    int segments = 28;
    gl.color(clamp255(r * 0.72), clamp255(g * 0.72), clamp255(b * 0.72), 255);
    gl.begin(7);
    for (int i = 0; i < segments; i++) {
        double a0 = Math.PI * 2.0 * i / segments;
        double a1 = Math.PI * 2.0 * (i + 1) / segments;
        double c0 = Math.cos(a0), s0 = Math.sin(a0);
        double c1 = Math.cos(a1), s1 = Math.sin(a1);
        gl.vertex3(boardWorldX(u + c0 * outer, vFront), startY + BOARD_CY + y + s0 * outer,
            boardWorldZ(u + c0 * outer, vFront));
        gl.vertex3(boardWorldX(u + c1 * outer, vFront), startY + BOARD_CY + y + s1 * outer,
            boardWorldZ(u + c1 * outer, vFront));
        gl.vertex3(boardWorldX(u + c1 * outer, vBack), startY + BOARD_CY + y + s1 * outer,
            boardWorldZ(u + c1 * outer, vBack));
        gl.vertex3(boardWorldX(u + c0 * outer, vBack), startY + BOARD_CY + y + s0 * outer,
            boardWorldZ(u + c0 * outer, vBack));
    }
    gl.end();
}

void drawBoardBox(double u0, double v0, double u1, double v1, double y0, double y1,
                  int r, int g, int b, int a) {
    double x1 = boardWorldX(u0, v0);
    double z1 = boardWorldZ(u0, v0);
    double x2 = boardWorldX(u1, v1);
    double z2 = boardWorldZ(u1, v1);
    double x = Math.min(x1, x2);
    double z = Math.min(z1, z2);
    double w = Math.abs(x2 - x1);
    double d = Math.abs(z2 - z1);
    if (w < 0.0005 || d < 0.0005 || Math.abs(y1 - y0) < 0.0005) return;
    drawBox3D(x, startY + BOARD_CY + y0, z, w, y1 - y0, d, r, g, b, a);
}

void drawBoardQuad(double u0, double y0, double u1, double y1, double vOff,
                   int r, int g, int b, int a) {
    drawBoardQuad4(u0, y0, u1, y0, u1, y1, u0, y1, vOff, r, g, b, a);
}

void drawBoardQuad4(double u0, double y0, double u1, double y1,
                    double u2, double y2, double u3, double y3,
                    double vOff, int r, int g, int b, int a) {
    double cy = startY + BOARD_CY;
    gl.color(r, g, b, a);
    gl.begin(7);
    gl.vertex3(boardWorldX(u0, vOff), cy + y0, boardWorldZ(u0, vOff));
    gl.vertex3(boardWorldX(u1, vOff), cy + y1, boardWorldZ(u1, vOff));
    gl.vertex3(boardWorldX(u2, vOff), cy + y2, boardWorldZ(u2, vOff));
    gl.vertex3(boardWorldX(u3, vOff), cy + y3, boardWorldZ(u3, vOff));
    gl.end();
}

void drawBoardFlatCircle(double u, double y, double vOff, double radius,
                         int r, int g, int b, int a, int segments) {
    double cy = startY + BOARD_CY;
    gl.color(r, g, b, a);
    gl.begin(6);
    gl.vertex3(boardWorldX(u, vOff), cy + y, boardWorldZ(u, vOff));
    for (int i = 0; i <= segments; i++) {
        double ang = Math.PI * 2.0 * i / segments;
        double uu = u + Math.cos(ang) * radius;
        double yy = y + Math.sin(ang) * radius;
        gl.vertex3(boardWorldX(uu, vOff), cy + yy, boardWorldZ(uu, vOff));
    }
    gl.end();
}

void drawBoardRing(double u, double y, double vOff, double inner, double outer,
                   int r, int g, int b, int a, int segments) {
    double cy = startY + BOARD_CY;
    gl.color(r, g, b, a);
    gl.begin(7);
    for (int i = 0; i < segments; i++) {
        double a0 = Math.PI * 2.0 * i / segments;
        double a1 = Math.PI * 2.0 * (i + 1) / segments;
        double c0 = Math.cos(a0), s0 = Math.sin(a0);
        double c1 = Math.cos(a1), s1 = Math.sin(a1);
        gl.vertex3(boardWorldX(u + c0 * outer, vOff), cy + y + s0 * outer, boardWorldZ(u + c0 * outer, vOff));
        gl.vertex3(boardWorldX(u + c1 * outer, vOff), cy + y + s1 * outer, boardWorldZ(u + c1 * outer, vOff));
        gl.vertex3(boardWorldX(u + c1 * inner, vOff), cy + y + s1 * inner, boardWorldZ(u + c1 * inner, vOff));
        gl.vertex3(boardWorldX(u + c0 * inner, vOff), cy + y + s0 * inner, boardWorldZ(u + c0 * inner, vOff));
    }
    gl.end();
}

void drawBoardNumber(int value, double u, double y, double size) {
    String[] rows = digitRows(value);
    double total = size * 3.0;
    double left = u - total * 0.5;
    for (int row = 0; row < 5; row++) {
        for (int col = 0; col < 3; col++) {
            if (rows[row].charAt(col) != 'X') continue;
            double cx = left + col * size;
            double cy = y + (2 - row) * size;
            drawBoardQuad(cx, cy, cx + size * 0.85, cy + size * 0.85, -0.014,
                220, 210, 180, 150);
        }
    }
}

String[] digitRows(int digit) {
    if (digit == 0) return new String[]{"XXX", "X.X", "X.X", "X.X", "XXX"};
    if (digit == 1) return new String[]{".X.", "XX.", ".X.", ".X.", "XXX"};
    if (digit == 2) return new String[]{"XXX", "..X", "XXX", "X..", "XXX"};
    if (digit == 3) return new String[]{"XXX", "..X", "XXX", "..X", "XXX"};
    if (digit == 4) return new String[]{"X.X", "X.X", "XXX", "..X", "..X"};
    if (digit == 5) return new String[]{"XXX", "X..", "XXX", "..X", "XXX"};
    if (digit == 6) return new String[]{"XXX", "X..", "XXX", "X.X", "XXX"};
    if (digit == 7) return new String[]{"XXX", "..X", "..X", ".X.", ".X."};
    if (digit == 8) return new String[]{"XXX", "X.X", "XXX", "X.X", "XXX"};
    return new String[]{"XXX", "X.X", "XXX", "..X", "XXX"};
}

void drawSparks(float partialTicks) {
    if (client.getPlayer() == null) return;
    float viewerYaw = client.getPlayer().getYaw();
    float viewerPitch = client.getPlayer().getPitch();

    gl.depthMask(false);
    for (int i = 0; i < sparks.length; i++) {
        if (sparks[i][0] == 0) continue;
        double life = sparks[i][7] / sparks[i][8];
        int alpha = (int)(255 * (1.0 - life));
        if (alpha <= 4) continue;
        int r = roundWinner == 2 ? 255 : 120;
        int g = roundWinner == 2 ? 105 : 240;
        int b = roundWinner == 2 ? 105 : 140;
        double size = 0.045 * (1.0 - life * 0.4);

        gl.push();
        gl.translate(sparks[i][1], sparks[i][2], sparks[i][3]);
        gl.rotate(180.0f - viewerYaw, 0.0, 1.0, 0.0);
        gl.rotate(-viewerPitch, 1.0, 0.0, 0.0);
        gl.color(r, g, b, alpha);
        gl.begin(7);
        gl.vertex3(-size, -size, 0.0);
        gl.vertex3(-size, size, 0.0);
        gl.vertex3(size, size, 0.0);
        gl.vertex3(size, -size, 0.0);
        gl.end();
        gl.pop();
    }
    gl.depthMask(true);
}

void drawBox3D(double x, double y, double z, double w, double h, double d,
               int r, int g, int b, int a) {
    gl.color(clamp255(r * 0.40), clamp255(g * 0.40), clamp255(b * 0.40), a);
    gl.begin(7);
    gl.vertex3(x, y, z);
    gl.vertex3(x + w, y, z);
    gl.vertex3(x + w, y, z + d);
    gl.vertex3(x, y, z + d);
    gl.end();

    gl.color(r, g, b, a);
    gl.begin(7);
    gl.vertex3(x, y + h, z);
    gl.vertex3(x, y + h, z + d);
    gl.vertex3(x + w, y + h, z + d);
    gl.vertex3(x + w, y + h, z);
    gl.end();

    gl.color(clamp255(r * 0.75), clamp255(g * 0.75), clamp255(b * 0.75), a);
    gl.begin(7);
    gl.vertex3(x, y, z);
    gl.vertex3(x, y + h, z);
    gl.vertex3(x + w, y + h, z);
    gl.vertex3(x + w, y, z);
    gl.end();
    gl.begin(7);
    gl.vertex3(x, y, z + d);
    gl.vertex3(x + w, y, z + d);
    gl.vertex3(x + w, y + h, z + d);
    gl.vertex3(x, y + h, z + d);
    gl.end();

    gl.color(clamp255(r * 0.60), clamp255(g * 0.60), clamp255(b * 0.60), a);
    gl.begin(7);
    gl.vertex3(x, y, z);
    gl.vertex3(x, y, z + d);
    gl.vertex3(x, y + h, z + d);
    gl.vertex3(x, y + h, z);
    gl.end();
    gl.begin(7);
    gl.vertex3(x + w, y, z);
    gl.vertex3(x + w, y + h, z);
    gl.vertex3(x + w, y + h, z + d);
    gl.vertex3(x + w, y, z + d);
    gl.end();
}

int clamp255(double v) {
    if (v < 0) return 0;
    if (v > 255) return 255;
    return (int)v;
}

void onRenderTick(float partialTicks) {
    if (!isSpawned) return;
    netPanel();
    if (!client.getScreen().equals("")) return;

    int[] display = client.getDisplaySize();
    float sx = display[0] / 2.0f;
    float sy = display[1] / 2.0f;

    if (gameState == TT_OVER) {
        drawResult(sx, sy);
        return;
    }

    if (client.time() < bannerUntil && !banner.equals("")) {
        drawBanner(sx, sy);
    }

    if (turn == 1) {
        drawCenteredText("your turn", sx, sy + 22.0f, 0.95f, 0xFFFFFF);
        drawCenteredText("middle click to place  |  1-9", sx, sy + 39.0f, 0.62f, 0xAAAAAA);
    } else {
        drawCenteredText(waitText(), sx, sy + 24.0f, 0.80f, 0xDDDDDD);
    }
}

void drawResult(float sx, float sy) {
    String text = roundWinner == 1 ? "victory" : (roundWinner == 2 ? "you are loser" : "draw");
    int color = roundWinner == 1 ? 0x55FF55 : (roundWinner == 2 ? 0xFF5555 : 0xFFFF55);
    drawCenteredText(text, sx, sy - 22.0f, 2.8f, color);
    drawCenteredText("middle click to play again", sx, sy + 36.0f, 0.68f, 0xCCCCCC);
    drawCenteredText("U to pack up", sx, sy + 50.0f, 0.52f, 0x888888);
}

void drawTopPanel(float sx, float sy) {
    float x0 = sx - 170.0f;
    float y0 = 8.0f;
    float w = 340.0f;
    float h = 52.0f;

    render.roundedRect(x0 - 3.0f, y0 - 3.0f, x0 + w + 3.0f, y0 + h + 3.0f, 8.0f, 0x66000000);
    render.roundedRect(x0, y0, x0 + w, y0 + h, 7.0f, 0xE80A1424);
    render.rect(x0 + 2.0f, y0 + 1.0f, x0 + 58.0f, y0 + 3.0f, 0x887FE7FF);
    render.rect(x0 + w - 58.0f, y0 + 1.0f, x0 + w - 2.0f, y0 + 3.0f, 0x88FFD166);

    drawCenteredText("YOU", x0 + 56.0f, y0 + 5.0f, 0.55f, 0x7FE7FF);
    drawCenteredText("" + playerWins, x0 + 56.0f, y0 + 15.0f, 1.7f, 0xFFFFFF);
    drawCenteredText(opp("BOT"), x0 + 284.0f, y0 + 5.0f, 0.55f, 0xFFD166);
    drawCenteredText("" + botWins, x0 + 284.0f, y0 + 15.0f, 1.7f, 0xFFFFFF);

    drawCenteredText("DRAWS " + drawCount, sx, y0 + 5.0f, 0.50f, 0x8FA6B8);
    String state = gameState == TT_OVER ? "ROUND OVER" : (turn == 1 ? "YOUR TURN" : opp("BOT") + " TURN");
    drawCenteredText(state, sx, y0 + 19.0f, 0.58f, turn == 1 ? 0x7FE7FF : 0xFFD166);
    drawCenteredText("CELL " + (selectedIndex + 1), sx, y0 + 32.0f, 0.62f, 0xFFFFFF);

    drawCenteredText("ROUND " + roundNumber + "  |  FIRST TO " + firstTo,
        sx, y0 + h + 5.0f, 0.58f, 0x9FB3C8);
}

void drawBanner(float sx, float sy) {
    float scale = 2.0f;
    float tw = render.getFontWidth(banner) * scale;
    float top = sy - 92.0f;
    if (top < 64.0f) top = 64.0f;
    render.text(banner, sx - tw * 0.5f, top, scale, bannerColor, true);
}

void drawSummary(float sx, float sy) {
    float w = 304.0f;
    float h = 184.0f;
    float x0 = sx - w * 0.5f;
    float y0 = sy - h * 0.5f + 10.0f;

    boolean playerWonMatch = matchOver && playerWins >= firstTo;
    boolean botWonMatch = matchOver && botWins >= firstTo;
    String title;
    int titleColor;
    if (playerWonMatch) {
        title = "YOU WIN THE MATCH!";
        titleColor = 0x7FE7FF;
    } else if (botWonMatch) {
        title = opp("BOT") + " WINS THE MATCH";
        titleColor = 0xFF6B6B;
    } else if (roundWinner == 1) {
        title = "YOU WIN THE ROUND!";
        titleColor = 0x7FE7FF;
    } else if (roundWinner == 2) {
        title = opp("BOT") + " WINS THE ROUND";
        titleColor = 0xFF6B6B;
    } else {
        title = "DRAW";
        titleColor = 0xFFD166;
    }

    render.roundedRect(x0 - 4.0f, y0 - 4.0f, x0 + w + 4.0f, y0 + h + 4.0f, 12.0f, 0x88000000);
    render.roundedRect(x0, y0, x0 + w, y0 + h, 10.0f, 0xEF0A1424);
    render.rect(x0 + 2.0f, y0 + 1.0f, x0 + w - 2.0f, y0 + 3.0f, 0x7700E5FF);

    drawCenteredText(title, sx, y0 + 15.0f, 1.28f, titleColor);
    drawCenteredText(playerWins + "  -  " + botWins, sx, y0 + 49.0f, 2.2f, 0xFFFFFF);
    drawCenteredText("MATCH SCORE  |  DRAWS " + drawCount, sx, y0 + 86.0f, 0.58f, 0x9FB3C8);
    drawCenteredText("FIRST TO " + firstTo + "  |  " + botLevel.toUpperCase(),
        sx, y0 + 101.0f, 0.55f, 0x9FB3C8);

    render.rect(x0 + 22.0f, y0 + 120.0f, x0 + w - 22.0f, y0 + 121.0f, 0x3300E5FF);
    drawCenteredText(matchOver ? "MIDDLE CLICK TO REMATCH" : "MIDDLE CLICK FOR NEXT ROUND",
        sx, y0 + 133.0f, 0.66f, 0xFFFFFF);
    drawCenteredText("R = RESET MATCH  |  SPAWN KEY = PACK UP",
        sx, y0 + 150.0f, 0.48f, 0x8FA6B8);
}

void drawCenteredText(String text, float x, float y, float scale, int color) {
    if (text == null || text.equals("")) return;
    float w = render.getFontWidth(text) * scale;
    render.text(text, x - w * 0.5f, y, scale, color, true);
}

// ---------------------------------------------------------------- multiplayer (party chat)

int myID = -1, peerID = -1;
int netRole = 0;              // 0 = local, 1 = host, 2 = guest
String peerName = "Guest";
ArrayList<String> netQueue = new ArrayList<>();
long netLastSend = 0;
double netSize = 0;
String statPeer = "";
int netRound = 0, pendingRound = 0;

boolean netModeIs(String mode) {
    return modules.getSliderString(getScriptName(), "Mode").equals(mode);
}

void netBeginSpawn() {
    netRole = netModeIs("Host") ? 1 : 0;
    peerID = -1;
    peerName = "Guest";
    netQueue.clear();
    netRound = 0;
    pendingRound = 0;
    netNewSession();
}

void netAfterSpawn(double size) {
    netSize = size;
    if (netRole == 1) netSend("SP", startX + " " + startY + " " + startZ + " " + dirX + " " + dirZ
        + " " + size + " " + client.getUser());
}

// The trailing number keeps Hypixel from rejecting a repeated message.
void netSend(String cmd, String args) {
    if (netRole == 0) return;
    netQueue.add("/pc !TTT " + cmd + " " + myID + " " + args + " " + (client.time() % 100000L));
}

void netFlush() {
    if (netQueue.isEmpty() || client.time() - netLastSend < 1000L) return;
    netLastSend = client.time();
    client.chat(netQueue.remove(0));
}

void netLeave() {
    netQueue.clear();
    if (netRole != 0 && isSpawned) client.chat("/pc !TTT RM " + myID + " " + (client.time() % 100000L));
    netRole = 0;
    peerID = -1;
}

void netMsg(String text) {
    client.print(util.color("&7[&bTICTAC&7] &f" + text));
}

// The command is located by its tag, so any party chat format works.
boolean onChat(String message, int type) {
    String clean = util.strip(message);
    int at = clean.indexOf("!TTT ");
    if (at < 0 || !(netModeIs("Host") || netModeIs("Guest"))) return true;
    try {
        String[] a = clean.substring(at).trim().split(" ");
        String cmd = a[1];
        int id = Integer.parseInt(a[2]);
        if (id == myID) return false;

        if (cmd.equals("HI")) {
            if (netRole == 1 && isSpawned && peerID == -1) netAfterSpawn(netSize);
        } else if (cmd.equals("SP")) {
            if (!netModeIs("Guest")) return false;
            startX = Double.parseDouble(a[3]);
            startY = Double.parseDouble(a[4]);
            startZ = Double.parseDouble(a[5]);
            dirX = Double.parseDouble(a[6]);
            dirZ = Double.parseDouble(a[7]);
            perpX = dirZ;
            perpZ = -dirX;
            netQueue.clear();
            netRole = 2;
            peerID = id;
            peerName = a[9];
            isSpawned = true;
            netRound = 0;
            pendingRound = 0;
            netNewSession();
            statsFor(peerName);
            netStart(Double.parseDouble(a[8]));
            netSend("JN", id + " " + client.getUser());
            netMsg("Joined " + peerName + "'s game.");
        } else if (cmd.equals("JN")) {
            if (netRole == 1 && peerID == -1 && Integer.parseInt(a[3]) == myID) {
                peerID = id;
                peerName = a[4];
                statsFor(peerName);
                netMsg(peerName + " joined your game!");
            }
        } else if (id == peerID) {
            if (cmd.equals("RM")) {
                netMsg(peerName + " left the game.");
                isSpawned = false;
                netRole = 0;
                peerID = -1;
            } else {
                netData(cmd, a);
            }
        }
    } catch (Exception e) {
        return true;
    }
    return false;
}

// Guest pressing the spawn key asks a host who spawned earlier to resend.
void netAskHost() {
    netMsg("Looking for the host's game...");
    client.chat("/pc !TTT HI " + myID + " " + (client.time() % 100000L));
}

void netRestart() {
    netRound++;
    netSend("RS", "" + netRound);
}

void statsFor(String name) {
    if (!name.equals(statPeer)) {
        statPeer = name;
        resetStats();
    }
}

void drawPanel(String title, String nameA, String valueA, String nameB, String valueB, float y1) {
    int[] display = client.getDisplaySize();
    float rowH = render.getFontHeight() + 3;
    float x2 = display[0] - 6, x1 = x2 - 104;
    render.roundedRect(x1, y1, x2, y1 + rowH * 3 + 6, 4f, 0xB0111111);
    render.text(util.color("&6&l" + title), x1 + 6, y1 + 5, 1.0f, 0xFFFFAA00, true);
    drawPanelRow(x1, x2, y1 + 5 + rowH, "&e", nameA, valueA);
    drawPanelRow(x1, x2, y1 + 5 + rowH * 2, "&7", nameB, valueB);
}

void drawPanelRow(float x1, float x2, float y, String colour, String name, String value) {
    if (name.length() > 12) name = name.substring(0, 12);
    render.text(util.color(colour + name), x1 + 6, y, 1.0f, 0xFFFFFFFF, true);
    render.text(util.color("&f" + value), x2 - 6 - render.getFontWidth(value), y, 1.0f, 0xFFFFFFFF, true);
}

ArrayList<Integer> netMoves = new ArrayList<>();
int myWins = 0, oppWins = 0, ties = 0;

String opp(String bot) {
    return netRole == 0 ? bot : peerName;
}

String waitText() {
    if (netRole == 0) return "bot is thinking...";
    return peerID == -1 ? "waiting for an opponent..." : "waiting for " + peerName + "...";
}

void netNewSession() {
    netMoves.clear();
}

void resetStats() {
    myWins = 0;
    oppWins = 0;
    ties = 0;
}

void tally(int winner) {
    if (winner == 1) myWins++;
    else if (winner == 2) oppWins++;
    else ties++;
}

void netPanel() {
    drawPanel("WINS" + (ties > 0 ? " (" + ties + " draw)" : ""), client.getUser(), "" + myWins,
        opp("Bot"), "" + oppWins, 34f);
}

void userRestart() {
    if (netRole != 0) netRestart();
    startRound();
}

// A remote restart waits until our own board has finished the round.
void netEvents() {
    if (netRole != 0 && pendingRound > netRound && gameState == TT_OVER) {
        netRound = pendingRound;
        startRound();
    }
}

void netData(String cmd, String[] a) {
    if (cmd.equals("MV")) netMoves.add(Integer.parseInt(a[3]));
    else if (cmd.equals("RS")) pendingRound = Integer.parseInt(a[3]);
}

void netStart(double size) {
    showNumbers = modules.getSliderString(getScriptName(), "Cell Numbers").equals("On");
    boardDist = size;
    resetMatch();
}
