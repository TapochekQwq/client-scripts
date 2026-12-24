// Gomoku - a Raven B4 script minigame
// Press G while looking at open space to place the board.
// Aim at an intersection and middle click to place a black stone.

double startX = 0, startY = 0, startZ = 0;
boolean isSpawned = false;

double dirX = 0, dirZ = 1;
double perpX = 1, perpZ = 0;
double boardDist = 3.2;

final int SIZE = 15;
final double GRID = 0.24;
final double SPAN = (SIZE - 1) * GRID;
final double BOARD_Y = 1.0;

int[] board = new int[SIZE * SIZE];
int selected = 7 * SIZE + 7;
int lastMove = -1;
int turn = 1;

final int GM_PLAY = 0;
final int GM_OVER = 1;
int gameState = GM_PLAY;
boolean matchOver = false;
int roundWinner = 0;
int roundNumber = 1;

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

int[] winLine = new int[SIZE];
int winLineCount = 0;

long[] placedAt = new long[SIZE * SIZE];
double[][] sparks = new double[80][9];

void onLoad() {
    modules.registerSlider("Mode", "", 2, new String[]{"Bot", "Host", "Guest"});
    modules.registerSlider("Spawn Key", "", 0, new String[]{"U", "G", "M", "O", "T"});
    modules.registerSlider("Board Distance", " blocks", 3.2, 2.8, 4.2, 0.2);
    modules.registerSlider("Bot Level", "", 1, new String[]{"light", "normal", "high"});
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
            client.print(util.color("&7[&bGOMOKU&7] &fBoard packed up."));
        } else {
            if (netModeIs("Guest")) netAskHost();
            else spawnBoard();
        }
        return;
    }

    if (gameState == GM_OVER && keyName.equalsIgnoreCase("R")) {
        userRestart();
    }
}

boolean onMouse(int button, boolean state, int mouseX, int mouseY) {
    return true;
}

void spawnBoard() {
    Entity player = client.getPlayer();
    if (player == null) return;

    boardDist = modules.getSlider(getScriptName(), "Board Distance");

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
        client.print(util.color("&7[&bGOMOKU&7] &cNot enough flat space for the board."));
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
    client.print(util.color("&b&lGOMOKU &7- " + (netRole == 0 ? "you are black, bot is white" : "multiplayer, you move first")));
    client.print(util.color("&7Aim at an intersection &fthen middle click to place"));
    client.print(util.color("&7Connect five stones in a row to win."));
    client.print(util.color("&7Press &b" + modules.getSliderString(getScriptName(), "Spawn Key") + " &7again to pack up."));
}

boolean checkSpace(double ox, double oy, double oz) {
    int samples = 0;
    int badFloor = 0;
    int blockers = 0;

    for (double v = boardDist - 2.1; v <= boardDist + 2.1; v += 0.7) {
        for (double u = -2.1; u <= 2.1; u += 0.7) {
            int wx = (int) Math.floor(ox + u * perpX + v * dirX);
            int wz = (int) Math.floor(oz + u * perpZ + v * dirZ);
            Block floor = world.getBlockAt(wx, (int) Math.floor(oy) - 1, wz);
            samples++;
            if (floor == null || floor.name.contains("air") || floor.name.contains("water") || floor.name.contains("lava")) {
                badFloor++;
            }
            for (double h = 0.2; h <= 2.1; h += 0.6) {
                Block b = world.getBlockAt(wx, (int) Math.floor(oy + h), wz);
                if (b != null && !isSoft(b.name)) blockers++;
            }
        }
    }
    return samples > 0 && badFloor <= samples * 0.2 && blockers <= samples * 0.16;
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
    board = new int[SIZE * SIZE];
    placedAt = new long[SIZE * SIZE];
    turn = netRole == 2 ? 2 : 1;
    selected = 7 * SIZE + 7;
    lastMove = -1;
    winLineCount = 0;
    roundWinner = 0;
    gameState = GM_PLAY;
    matchOver = false;
    botDelay = 0;
    banner = "";
    bannerUntil = 0;
    sparks = new double[80][9];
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
        if (gameState == GM_OVER) {
            userRestart();
        } else if (gameState == GM_PLAY && turn == 1 && botDelay == 0) {
            tryPlace(selected);
        }
    }
    wasMiddleDown = middleDown;

    if (gameState == GM_PLAY && turn == 2) {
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
    double planeY = startY + BOARD_Y;
    if (dy >= -0.01) return;

    double t = (planeY - eye.y) / dy;
    if (t <= 0 || t > 20) return;

    double hx = eye.x + dx * t;
    double hz = eye.z + dz * t;
    double cx = startX + dirX * boardDist;
    double cz = startZ + dirZ * boardDist;
    double u = (hx - cx) * perpX + (hz - cz) * perpZ;
    double v = (hx - cx) * dirX + (hz - cz) * dirZ;
    if (Math.abs(u) > SPAN * 0.5 + 0.25 || Math.abs(v) > SPAN * 0.5 + 0.25) return;

    int col = (int) Math.round((u + SPAN * 0.5) / GRID);
    int row = (int) Math.round((v + SPAN * 0.5) / GRID);
    if (col < 0) col = 0;
    if (col >= SIZE) col = SIZE - 1;
    if (row < 0) row = 0;
    if (row >= SIZE) row = SIZE - 1;
    selected = row * SIZE + col;
}

void tryPlace(int index) {
    if (gameState != GM_PLAY || turn != 1 || index < 0 || index >= board.length) return;
    if (board[index] != 0) {
        showBanner("That point is taken", 0xFF6B6B);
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
    lastMove = index;
    if (!silent) client.playSound("random.successful_hit", 0.5f, player == 1 ? 1.25f : 0.85f);

    if (winnerFrom(index, player)) {
        endRound(player);
        return;
    }
    if (isFull()) {
        endRound(0);
        return;
    }

    turn = 3 - player;
    if (turn == 2) {
        botDelay = botLevel.equals("light") ? 18 : (botLevel.equals("normal") ? 16 : 12);
    } else {
        botDelay = 0;
    }
}

boolean winnerFrom(int index, int player) {
    int row = index / SIZE;
    int col = index % SIZE;
    int[][] dirs = {{1, 0}, {0, 1}, {1, 1}, {1, -1}};
    for (int d = 0; d < 4; d++) {
        int dc = dirs[d][0], dr = dirs[d][1];
        int count = 1 + countDir(col, row, dc, dr, player) + countDir(col, row, -dc, -dr, player);
        if (count >= 5) {
            collectWinLine(col, row, dc, dr, player);
            return true;
        }
    }
    return false;
}

int countDir(int col, int row, int dc, int dr, int player) {
    int count = 0;
    int c = col + dc;
    int r = row + dr;
    while (c >= 0 && c < SIZE && r >= 0 && r < SIZE && board[r * SIZE + c] == player) {
        count++;
        c += dc;
        r += dr;
    }
    return count;
}

void collectWinLine(int col, int row, int dc, int dr, int player) {
    int sc = col, sr = row;
    while (sc - dc >= 0 && sc - dc < SIZE && sr - dr >= 0 && sr - dr < SIZE
        && board[(sr - dr) * SIZE + (sc - dc)] == player) {
        sc -= dc;
        sr -= dr;
    }
    winLineCount = 0;
    int c = sc, r = sr;
    while (c >= 0 && c < SIZE && r >= 0 && r < SIZE && board[r * SIZE + c] == player) {
        if (winLineCount < winLine.length) winLine[winLineCount++] = r * SIZE + c;
        c += dc;
        r += dr;
    }
}

boolean wouldWin(int index, int player) {
    int row = index / SIZE;
    int col = index % SIZE;
    int[][] dirs = {{1, 0}, {0, 1}, {1, 1}, {1, -1}};
    for (int d = 0; d < 4; d++) {
        int dc = dirs[d][0], dr = dirs[d][1];
        int count = 1 + countDir(col, row, dc, dr, player) + countDir(col, row, -dc, -dr, player);
        if (count >= 5) return true;
    }
    return false;
}

boolean isFull() {
    for (int i = 0; i < board.length; i++) {
        if (board[i] == 0) return false;
    }
    return true;
}

void endRound(int winner) {
    tally(winner);
    gameState = GM_OVER;
    roundWinner = winner;
    if (winner == 0) winLineCount = 0;

    if (!silent) {
        if (winner == 1) client.playSound("random.levelup", 1.0f, 1.1f);
        else if (winner == 2) client.playSound("random.pop", 0.8f, 0.75f);
        else client.playSound("random.orb", 0.8f, 0.9f);
    }
    spawnSparks(startX + dirX * boardDist, startY + BOARD_Y + 0.7,
        startZ + dirZ * boardDist, winner == 0 ? 30 : 64);
}

void showBanner(String text, int color) {
    banner = text;
    bannerColor = color;
    bannerUntil = silent ? 0 : client.time() + 2200;
}

int chooseBotMove(String level) {
    int[] moves = candidateMoves();
    if (moves.length == 0) return -1;

    if (level.equals("light")) {
        return moves[(int)(Math.random() * moves.length)];
    }
    if (level.equals("normal")) {
        return bestHeuristicMove(moves);
    }
    return bestTwoPlyMove(moves, 16);
}

int[] candidateMoves() {
    int[] out = new int[SIZE * SIZE];
    int count = 0;
    boolean any = false;
    for (int i = 0; i < board.length; i++) {
        if (board[i] != 0) {
            any = true;
            break;
        }
    }
    if (!any) {
        int[] center = new int[]{7 * SIZE + 7};
        return center;
    }

    for (int row = 0; row < SIZE; row++) {
        for (int col = 0; col < SIZE; col++) {
            int index = row * SIZE + col;
            if (board[index] != 0) continue;
            if (hasNeighbor(col, row, 2)) out[count++] = index;
        }
    }
    if (count == 0) {
        for (int i = 0; i < board.length; i++) {
            if (board[i] == 0) out[count++] = i;
        }
    }

    int[] result = new int[count];
    for (int i = 0; i < count; i++) result[i] = out[i];
    return result;
}

boolean hasNeighbor(int col, int row, int radius) {
    for (int dr = -radius; dr <= radius; dr++) {
        for (int dc = -radius; dc <= radius; dc++) {
            if (dc == 0 && dr == 0) continue;
            int c = col + dc, r = row + dr;
            if (c >= 0 && c < SIZE && r >= 0 && r < SIZE && board[r * SIZE + c] != 0) return true;
        }
    }
    return false;
}

int scoreMove(int index, int player) {
    if (board[index] != 0) return -1;
    int row = index / SIZE;
    int col = index % SIZE;
    int[][] dirs = {{1, 0}, {0, 1}, {1, 1}, {1, -1}};
    board[index] = player;
    int score = 0;

    for (int d = 0; d < 4; d++) {
        int dc = dirs[d][0], dr = dirs[d][1];
        int pos = countDir(col, row, dc, dr, player);
        int neg = countDir(col, row, -dc, -dr, player);
        int total = pos + neg + 1;
        int open = 0;
        int c1 = col + dc * (pos + 1), r1 = row + dr * (pos + 1);
        if (c1 >= 0 && c1 < SIZE && r1 >= 0 && r1 < SIZE && board[r1 * SIZE + c1] == 0) open++;
        int c2 = col - dc * (neg + 1), r2 = row - dr * (neg + 1);
        if (c2 >= 0 && c2 < SIZE && r2 >= 0 && r2 < SIZE && board[r2 * SIZE + c2] == 0) open++;
        score += patternScore(total, open);

        for (int offset = -4; offset <= 0; offset++) {
            int own = 0;
            boolean blocked = false;
            for (int k = 0; k < 5; k++) {
                int c = col + dc * (offset + k);
                int r = row + dr * (offset + k);
                if (c < 0 || c >= SIZE || r < 0 || r >= SIZE) {
                    blocked = true;
                    break;
                }
                int v = board[r * SIZE + c];
                if (v == player) own++;
                else if (v != 0) {
                    blocked = true;
                    break;
                }
            }
            if (blocked) continue;
            if (own == 4) score += 120000;
            else if (own == 3) score += 8000;
            else if (own == 2) score += 400;
        }
    }

    board[index] = 0;
    return score;
}

int patternScore(int total, int open) {
    if (total >= 5) return 10000000;
    if (total == 4) {
        if (open == 2) return 1000000;
        if (open == 1) return 120000;
        return 10000;
    }
    if (total == 3) {
        if (open == 2) return 50000;
        if (open == 1) return 6000;
        return 500;
    }
    if (total == 2) {
        if (open == 2) return 600;
        if (open == 1) return 120;
        return 10;
    }
    if (total == 1) {
        if (open == 2) return 12;
        if (open == 1) return 2;
    }
    return 0;
}

int bestHeuristicMove(int[] moves) {
    int block = -1;
    int blockOffense = -1;

    for (int i = 0; i < moves.length; i++) {
        int index = moves[i];
        board[index] = 2;
        boolean win = wouldWin(index, 2);
        board[index] = 0;
        if (win) return index;
    }

    for (int i = 0; i < moves.length; i++) {
        int index = moves[i];
        board[index] = 1;
        boolean win = wouldWin(index, 1);
        board[index] = 0;
        if (win) {
            int off = scoreMove(index, 2);
            if (off > blockOffense) {
                blockOffense = off;
                block = index;
            }
        }
    }
    if (block >= 0) return block;

    int bestIndex = moves[0];
    int bestScore = -1;
    for (int i = 0; i < moves.length; i++) {
        int index = moves[i];
        int offense = scoreMove(index, 2);
        int defense = scoreMove(index, 1);
        int col = index % SIZE;
        int row = index / SIZE;
        int center = 28 - (Math.abs(col - 7) + Math.abs(row - 7)) * 2;
        int score = offense + (int)(defense * 0.95) + center;
        if (score > bestScore) {
            bestScore = score;
            bestIndex = index;
        }
    }
    return bestIndex;
}

int bestTwoPlyMove(int[] moves, int topN) {
    int block = -1;
    int blockOffense = -1;

    for (int i = 0; i < moves.length; i++) {
        int index = moves[i];
        board[index] = 2;
        boolean win = wouldWin(index, 2);
        board[index] = 0;
        if (win) return index;
    }

    for (int i = 0; i < moves.length; i++) {
        int index = moves[i];
        board[index] = 1;
        boolean win = wouldWin(index, 1);
        board[index] = 0;
        if (win) {
            int off = scoreMove(index, 2);
            if (off > blockOffense) {
                blockOffense = off;
                block = index;
            }
        }
    }
    if (block >= 0) return block;

    int n = Math.min(topN, moves.length);
    int[] topIdx = new int[n];
    int[] topScore = new int[n];
    for (int i = 0; i < n; i++) {
        topIdx[i] = -1;
        topScore[i] = -99999999;
    }

    for (int i = 0; i < moves.length; i++) {
        int index = moves[i];
        int offense = scoreMove(index, 2);
        int defense = scoreMove(index, 1);
        int col = index % SIZE;
        int row = index / SIZE;
        int center = 28 - (Math.abs(col - 7) + Math.abs(row - 7)) * 2;
        int score = offense + (int)(defense * 0.95) + center;

        if (score <= topScore[n - 1]) continue;
        int pos = n - 1;
        while (pos > 0 && score > topScore[pos - 1]) {
            topScore[pos] = topScore[pos - 1];
            topIdx[pos] = topIdx[pos - 1];
            pos--;
        }
        topScore[pos] = score;
        topIdx[pos] = index;
    }

    int bestIndex = moves[0];
    int bestValue = -99999999;
    for (int i = 0; i < n; i++) {
        int index = topIdx[i];
        if (index < 0) continue;

        board[index] = 2;
        int[] replies = candidateMoves();
        int oppBest = 0;
        boolean oppWin = false;
        for (int j = 0; j < replies.length; j++) {
            int reply = replies[j];
            if (board[reply] != 0) continue;
            int score = scoreMove(reply, 1);
            if (score > oppBest) oppBest = score;
            if (score >= 10000000) oppWin = true;
        }
        board[index] = 0;

        int value = topScore[i] - (oppWin ? 5000000 : (int)(oppBest * 0.85));
        if (value > bestValue) {
            bestValue = value;
            bestIndex = index;
        }
    }
    return bestIndex;
}

void spawnSparks(double cx, double cy, double cz, int count) {
    int spawned = 0;
    for (int i = 0; i < sparks.length && spawned < count; i++) {
        if (sparks[i][0] == 1) continue;
        sparks[i][0] = 1;
        sparks[i][1] = cx + (Math.random() - 0.5) * 2.8;
        sparks[i][2] = cy;
        sparks[i][3] = cz + (Math.random() - 0.5) * 2.8;
        sparks[i][4] = (Math.random() - 0.5) * 0.11;
        sparks[i][5] = 0.05 + Math.random() * 0.13;
        sparks[i][6] = (Math.random() - 0.5) * 0.11;
        sparks[i][7] = 0;
        sparks[i][8] = 24 + Math.random() * 24;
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

    drawTable();
    drawGrid();
    drawStones();
    drawSelection();
    drawWinLine();
    drawSparks(partialTicks);

    gl.enable(2884);
    gl.texture2d(true);
    gl.enableItemLighting(false);
    gl.pop();
}

double tableWorldX(double u, double v) {
    return startX + dirX * (boardDist + v) + perpX * u;
}

double tableWorldZ(double u, double v) {
    return startZ + dirZ * (boardDist + v) + perpZ * u;
}

double pointU(int col) {
    return (col - 7) * GRID;
}

double pointV(int row) {
    return (row - 7) * GRID;
}

void drawTable() {
    double half = SPAN * 0.5 + 0.30;
    drawTableBox(-1.82, -1.82, -1.68, -1.68, 0.0, 0.22, 35, 30, 26, 255);
    drawTableBox(1.68, -1.82, 1.82, -1.68, 0.0, 0.22, 35, 30, 26, 255);
    drawTableBox(-1.82, 1.68, -1.68, 1.82, 0.0, 0.22, 35, 30, 26, 255);
    drawTableBox(1.68, 1.68, 1.82, 1.82, 0.0, 0.22, 35, 30, 26, 255);

    drawTableBox(-2.0, -2.0, 2.0, 2.0, 0.22, 0.75, 50, 34, 22, 255);
    drawTableBox(-1.9, -1.9, 1.9, 1.9, 0.97, 0.03, 84, 56, 33, 255);
    drawTableBox(-1.86, -1.86, 1.86, 1.86, 1.0, 0.018, 207, 171, 117, 255);

    drawTableBox(-half, -half, half, -1.86, 1.0, 0.055, 68, 43, 26, 255);
    drawTableBox(-half, 1.86, half, half, 1.0, 0.055, 68, 43, 26, 255);
    drawTableBox(-half, -1.86, -1.86, 1.86, 1.0, 0.055, 68, 43, 26, 255);
    drawTableBox(1.86, -1.86, half, 1.86, 1.0, 0.055, 68, 43, 26, 255);
}

void drawGrid() {
    double y = 1.026;
    for (int i = 0; i < SIZE; i++) {
        double p = (i - 7) * GRID;
        drawTableBox(p - 0.006, -SPAN * 0.5, p + 0.006, SPAN * 0.5, y, 0.003, 64, 45, 27, 205);
        drawTableBox(-SPAN * 0.5, p - 0.006, SPAN * 0.5, p + 0.006, y, 0.003, 64, 45, 27, 205);
    }

    int[][] stars = {{3, 3}, {3, 11}, {11, 3}, {11, 11}, {7, 7}};
    for (int i = 0; i < stars.length; i++) {
        double u = pointU(stars[i][0]);
        double v = pointV(stars[i][1]);
        drawTableCircle(u, v, y + 0.008, 0.038, 52, 35, 22, 235, 12);
    }

}

void drawStones() {
    long now = client.time();
    for (int index = 0; index < board.length; index++) {
        if (board[index] == 0) continue;
        int col = index % SIZE;
        int row = index / SIZE;
        double u = pointU(col);
        double v = pointV(row);
        double cx = tableWorldX(u, v);
        double cz = tableWorldZ(u, v);

        double t = 1.0;
        if (placedAt[index] > 0) {
            t = (now - placedAt[index]) / 160.0;
            if (t < 0) t = 0;
            if (t > 1) t = 1;
        }
        double drop = (1.0 - t) * 0.34;
        double scale = 0.72 + 0.28 * t;

        drawTableCircle(u, v, BOARD_Y + 0.033, 0.105,
            8, 6, 4, (int)(70 * t), 14);
        drawStoneSphere(cx, startY + BOARD_Y + 0.110 + drop, cz,
            0.092 * scale, board[index]);
    }
}

void drawStoneSphere(double cx, double cy, double cz, double radius, int player) {
    int stacks = 8;
    int slices = 10;
    double lx = -0.42, ly = 0.82, lz = 0.39;
    double ll = Math.sqrt(lx * lx + ly * ly + lz * lz);
    lx /= ll;
    ly /= ll;
    lz /= ll;
    int baseR = player == 1 ? 27 : 238;
    int baseG = player == 1 ? 29 : 234;
    int baseB = player == 1 ? 35 : 224;

    gl.begin(7);
    for (int i = 0; i < stacks; i++) {
        double lat0 = Math.PI * (-0.5 + (double)i / stacks);
        double lat1 = Math.PI * (-0.5 + (double)(i + 1) / stacks);
        double y0 = Math.sin(lat0);
        double r0 = Math.cos(lat0);
        double y1 = Math.sin(lat1);
        double r1 = Math.cos(lat1);
        for (int j = 0; j < slices; j++) {
            double lon0 = Math.PI * 2.0 * j / slices;
            double lon1 = Math.PI * 2.0 * (j + 1) / slices;
            stoneVertex(cx, cy, cz, radius, r0, y0, lon0, baseR, baseG, baseB, lx, ly, lz);
            stoneVertex(cx, cy, cz, radius, r0, y0, lon1, baseR, baseG, baseB, lx, ly, lz);
            stoneVertex(cx, cy, cz, radius, r1, y1, lon1, baseR, baseG, baseB, lx, ly, lz);
            stoneVertex(cx, cy, cz, radius, r1, y1, lon0, baseR, baseG, baseB, lx, ly, lz);
        }
    }
    gl.end();
}

void stoneVertex(double cx, double cy, double cz, double radius,
                 double rr, double yy, double lon,
                 int baseR, int baseG, int baseB,
                 double lx, double ly, double lz) {
    double nx = rr * Math.cos(lon);
    double nz = rr * Math.sin(lon);
    double d = nx * lx + yy * ly + nz * lz;
    double sh = 0.38 + 0.62 * Math.max(0.0, d);
    double spec = Math.pow(Math.max(0.0, d), 16.0) * (baseR < 80 ? 0.95 : 0.30);
    int r = clamp255(baseR * sh + 255 * spec);
    int g = clamp255(baseG * sh + 250 * spec);
    int b = clamp255(baseB * sh + 240 * spec);
    gl.color(r, g, b, 255);
    gl.vertex3(cx + nx * radius, cy + yy * radius, cz + nz * radius);
}

void drawSelection() {
    if (gameState == GM_PLAY && turn == 1) {
        int col = selected % SIZE;
        int row = selected / SIZE;
        double u = pointU(col);
        double v = pointV(row);
        boolean taken = board[selected] != 0;
        double pulse = 0.65 + 0.35 * Math.sin(client.time() / 150.0);
        int cr = taken ? 255 : 255;
        int cg = taken ? 90 : 215;
        int cb = taken ? 90 : 90;

        drawTableRing(u, v, BOARD_Y + 0.034, 0.115, 0.155, cr, cg, cb,
            (int)(160 + 70 * pulse), 24);
        drawTableRing(u, v, BOARD_Y + 0.036, 0.165, 0.180, cr, cg, cb, 90, 24);

        double cx = tableWorldX(u, v);
        double cz = tableWorldZ(u, v);
        drawBox3D(cx - 0.012, startY + BOARD_Y + 0.04, cz - 0.012, 0.024, 0.34, 0.024,
            cr, cg, cb, 75);
        drawGlowBall(cx, startY + BOARD_Y + 0.39, cz, 0.036, cr, cg, cb, 220);
    }

    if (lastMove >= 0 && board[lastMove] != 0) {
        int col = lastMove % SIZE;
        int row = lastMove / SIZE;
        drawTableRing(pointU(col), pointV(row), BOARD_Y + 0.038, 0.112, 0.140,
            255, 210, 95, 190, 22);
    }
}

void drawWinLine() {
    if (winLineCount < 5) return;
    gl.depthMask(false);
    gl.disable(2929);
    gl.lineWidth(6.0f);
    gl.color(255, 220, 95, 235);
    gl.begin(3);
    for (int i = 0; i < winLineCount - 1; i++) {
        int a = winLine[i];
        int b = winLine[i + 1];
        gl.vertex3(tableWorldX(pointU(a % SIZE), pointV(a / SIZE)),
            startY + BOARD_Y + 0.24, tableWorldZ(pointU(a % SIZE), pointV(a / SIZE)));
        gl.vertex3(tableWorldX(pointU(b % SIZE), pointV(b / SIZE)),
            startY + BOARD_Y + 0.24, tableWorldZ(pointU(b % SIZE), pointV(b / SIZE)));
    }
    gl.end();
    gl.enable(2929);
    gl.depthMask(true);

    for (int i = 0; i < winLineCount; i++) {
        int index = winLine[i];
        drawTableRing(pointU(index % SIZE), pointV(index / SIZE), BOARD_Y + 0.23,
            0.12, 0.155, 255, 225, 100, 220, 22);
    }
}

void drawGlowBall(double cx, double cy, double cz, double radius,
                  int r, int g, int b, int a) {
    int stacks = 5;
    int slices = 8;
    gl.begin(7);
    for (int i = 0; i < stacks; i++) {
        double l0 = Math.PI * (-0.5 + (double)i / stacks);
        double l1 = Math.PI * (-0.5 + (double)(i + 1) / stacks);
        double y0 = Math.sin(l0) * radius;
        double rr0 = Math.cos(l0) * radius;
        double y1 = Math.sin(l1) * radius;
        double rr1 = Math.cos(l1) * radius;
        for (int j = 0; j < slices; j++) {
            double a0 = Math.PI * 2.0 * j / slices;
            double a1 = Math.PI * 2.0 * (j + 1) / slices;
            gl.color(r, g, b, a);
            gl.vertex3(cx + rr0 * Math.cos(a0), cy + y0, cz + rr0 * Math.sin(a0));
            gl.vertex3(cx + rr0 * Math.cos(a1), cy + y0, cz + rr0 * Math.sin(a1));
            gl.vertex3(cx + rr1 * Math.cos(a1), cy + y1, cz + rr1 * Math.sin(a1));
            gl.vertex3(cx + rr1 * Math.cos(a0), cy + y1, cz + rr1 * Math.sin(a0));
        }
    }
    gl.end();
}

void drawTableBox(double u0, double v0, double u1, double v1, double yOff, double h,
                  int r, int g, int b, int a) {
    double x1 = tableWorldX(u0, v0);
    double z1 = tableWorldZ(u0, v0);
    double x2 = tableWorldX(u1, v1);
    double z2 = tableWorldZ(u1, v1);
    double x = Math.min(x1, x2);
    double z = Math.min(z1, z2);
    double w = Math.abs(x2 - x1);
    double d = Math.abs(z2 - z1);
    if (w < 0.0005 || d < 0.0005 || h < 0.0005) return;
    drawBox3D(x, startY + yOff, z, w, h, d, r, g, b, a);
}

void drawTableCircle(double u, double v, double yOff, double radius,
                     int r, int g, int b, int a, int segments) {
    double cx = tableWorldX(u, v);
    double cz = tableWorldZ(u, v);
    double y = startY + yOff;
    gl.color(r, g, b, a);
    gl.begin(6);
    gl.vertex3(cx, y, cz);
    for (int i = 0; i <= segments; i++) {
        double ang = Math.PI * 2.0 * i / segments;
        gl.vertex3(cx + Math.cos(ang) * radius, y, cz + Math.sin(ang) * radius);
    }
    gl.end();
}

void drawTableRing(double u, double v, double yOff, double inner, double outer,
                   int r, int g, int b, int a, int segments) {
    double cx = tableWorldX(u, v);
    double cz = tableWorldZ(u, v);
    double y = startY + yOff;
    gl.color(r, g, b, a);
    gl.begin(7);
    for (int i = 0; i < segments; i++) {
        double a0 = Math.PI * 2.0 * i / segments;
        double a1 = Math.PI * 2.0 * (i + 1) / segments;
        double c0 = Math.cos(a0), s0 = Math.sin(a0);
        double c1 = Math.cos(a1), s1 = Math.sin(a1);
        gl.vertex3(cx + c0 * outer, y, cz + s0 * outer);
        gl.vertex3(cx + c1 * outer, y, cz + s1 * outer);
        gl.vertex3(cx + c1 * inner, y, cz + s1 * inner);
        gl.vertex3(cx + c0 * inner, y, cz + s0 * inner);
    }
    gl.end();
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
        int r = roundWinner == 2 ? 255 : 255;
        int g = roundWinner == 2 ? 105 : 220;
        int b = roundWinner == 2 ? 105 : 120;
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

    if (gameState == GM_OVER) {
        drawResult(sx, sy);
        return;
    }

    if (turn == 1) {
        drawCenteredText("your turn", sx, sy + 22.0f, 0.95f, 0xFFFFFF);
        drawCenteredText("middle click to place  |  " + coordLabel(selected),
            sx, sy + 39.0f, 0.62f, 0xAAAAAA);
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

String coordLabel(int index) {
    if (index < 0 || index >= board.length) return "--";
    int col = index % SIZE;
    int row = index / SIZE;
    return "" + (char)('A' + col) + (row + 1);
}

void drawTopPanel(float sx, float sy) {
    float w = 300.0f;
    float h = 46.0f;
    float x0 = sx - w * 0.5f;
    float y0 = 10.0f;

    render.roundedRect(x0 - 3.0f, y0 - 3.0f, x0 + w + 3.0f, y0 + h + 3.0f, 8.0f, 0x55000000);
    render.roundedRect(x0, y0, x0 + w, y0 + h, 7.0f, 0xE60D131B);
    render.rect(x0 + 2.0f, y0 + 1.0f, x0 + 62.0f, y0 + 2.0f, 0x667FE7FF);
    render.rect(x0 + w - 62.0f, y0 + 1.0f, x0 + w - 2.0f, y0 + 2.0f, 0x66E8E3D5);
    render.rect(x0 + 97.0f, y0 + 8.0f, x0 + 98.0f, y0 + h - 8.0f, 0x22FFFFFF);
    render.rect(x0 + w - 98.0f, y0 + 8.0f, x0 + w - 97.0f, y0 + h - 8.0f, 0x22FFFFFF);

    drawStoneIcon(x0 + 25.0f, y0 + 23.0f, 6.0f, 1);
    drawCenteredText("You", x0 + 54.0f, y0 + 7.0f, 0.52f, 0x8FA6B8);
    drawCenteredText("" + playerWins, x0 + 54.0f, y0 + 17.0f, 1.30f, 0xFFFFFF);

    drawStoneIcon(x0 + w - 25.0f, y0 + 23.0f, 6.0f, 2);
    drawCenteredText(opp("Bot"), x0 + w - 54.0f, y0 + 7.0f, 0.52f, 0x8FA6B8);
    drawCenteredText("" + botWins, x0 + w - 54.0f, y0 + 17.0f, 1.30f, 0xFFFFFF);

    drawCenteredText("Round " + roundNumber, sx, y0 + 6.0f, 0.48f, 0x8FA6B8);
    String state = gameState == GM_OVER ? "Round over" : (turn == 1 ? "Your turn" : (netRole == 0 ? "Bot is thinking" : waitText()));
    drawCenteredText(state, sx, y0 + 17.0f, 0.68f, turn == 1 ? 0xFFD166 : 0xBFD9E8);
    String sub = "First to " + firstTo + (drawCount > 0 ? "  |  Draws " + drawCount : "");
    drawCenteredText(sub, sx, y0 + 31.0f, 0.46f, 0x8FA6B8);
}

void drawStoneIcon(float x, float y, float radius, int owner) {
    if (owner == 2) {
        render.roundedRect(x - radius - 1.0f, y - radius - 1.0f,
            x + radius + 1.0f, y + radius + 1.0f, radius + 1.0f, 0xFF615D55);
    }
    int color = owner == 1 ? 0xFF15171D : 0xFFEDE8DC;
    render.roundedRect(x - radius, y - radius, x + radius, y + radius, radius, color);
    int shine = owner == 1 ? 0x33FFFFFF : 0x66FFFFFF;
    render.roundedRect(x - radius * 0.58f, y - radius * 0.58f,
        x - radius * 0.08f, y - radius * 0.08f, radius * 0.35f, shine);
}

void drawBanner(float sx, float sy) {
    float scale = 2.0f;
    float tw = render.getFontWidth(banner) * scale;
    float top = sy - 92.0f;
    if (top < 64.0f) top = 64.0f;
    render.roundedRect(sx - tw * 0.5f - 12.0f, top - 4.0f,
        sx + tw * 0.5f + 12.0f, top + 28.0f, 7.0f, 0x77000000);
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
        title = "You win the match!";
        titleColor = 0x7FE7FF;
    } else if (botWonMatch) {
        title = opp("Bot") + " wins the match";
        titleColor = 0xFF6B6B;
    } else if (roundWinner == 1) {
        title = "You win the round!";
        titleColor = 0x7FE7FF;
    } else if (roundWinner == 2) {
        title = opp("Bot") + " wins the round";
        titleColor = 0xFF6B6B;
    } else {
        title = "Draw";
        titleColor = 0xFFD166;
    }

    render.roundedRect(x0 - 4.0f, y0 - 4.0f, x0 + w + 4.0f, y0 + h + 4.0f, 12.0f, 0x88000000);
    render.roundedRect(x0, y0, x0 + w, y0 + h, 10.0f, 0xEF0A1424);
    render.rect(x0 + 2.0f, y0 + 1.0f, x0 + w - 2.0f, y0 + 3.0f, 0x7700E5FF);

    drawCenteredText(title, sx, y0 + 15.0f, 1.28f, titleColor);
    drawCenteredText(playerWins + "  -  " + botWins, sx, y0 + 49.0f, 2.2f, 0xFFFFFF);
    drawCenteredText("Match score  |  Draws " + drawCount, sx, y0 + 86.0f, 0.58f, 0x9FB3C8);
    drawCenteredText("First to " + firstTo + "  |  " + botLevel,
        sx, y0 + 101.0f, 0.55f, 0x9FB3C8);

    render.rect(x0 + 22.0f, y0 + 120.0f, x0 + w - 22.0f, y0 + 121.0f, 0x3300E5FF);
    drawCenteredText(matchOver ? "Middle click to rematch" : "Middle click for next round",
        sx, y0 + 133.0f, 0.66f, 0xFFFFFF);
    drawCenteredText("R = reset match  |  Spawn key = pack up",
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
    netQueue.add("/pc !GMK " + cmd + " " + myID + " " + args + " " + (client.time() % 100000L));
}

void netFlush() {
    if (netQueue.isEmpty() || client.time() - netLastSend < 1000L) return;
    netLastSend = client.time();
    client.chat(netQueue.remove(0));
}

void netLeave() {
    netQueue.clear();
    if (netRole != 0 && isSpawned) client.chat("/pc !GMK RM " + myID + " " + (client.time() % 100000L));
    netRole = 0;
    peerID = -1;
}

void netMsg(String text) {
    client.print(util.color("&7[&bGOMOKU&7] &f" + text));
}

// The command is located by its tag, so any party chat format works.
boolean onChat(String message, int type) {
    String clean = util.strip(message);
    int at = clean.indexOf("!GMK ");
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
    client.chat("/pc !GMK HI " + myID + " " + (client.time() % 100000L));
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
    if (netRole != 0 && pendingRound > netRound && gameState == GM_OVER) {
        netRound = pendingRound;
        startRound();
    }
}

void netData(String cmd, String[] a) {
    if (cmd.equals("MV")) netMoves.add(Integer.parseInt(a[3]));
    else if (cmd.equals("RS")) pendingRound = Integer.parseInt(a[3]);
}

void netStart(double size) {
    boardDist = size;
    resetMatch();
}
