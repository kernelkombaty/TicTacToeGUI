// ─────────────────────────────────────────────
//  Compile & run:
//    javac -cp sqlite-jdbc-3.42.0.0.jar TicTacToeGUI.java
//    java  -cp .:sqlite-jdbc-3.42.0.0.jar TicTacToeGUI   (Linux/macOS)
//    java  -cp .;sqlite-jdbc-3.42.0.0.jar TicTacToeGUI   (Windows)
// ─────────────────────────────────────────────

import java.awt.*;
import java.awt.event.*;
import java.sql.*;
import java.util.*;
import java.util.List;
import javax.swing.*;
import javax.swing.border.*;
import javax.swing.table.*;

// ─────────────────────────────────────────────
//  Player
// ─────────────────────────────────────────────    
class Player {
    private String name;
    private char symbol;

    public Player(String name, char symbol) {
        this.name   = name;
        this.symbol = symbol;
    }

    public String getName()   { return name; }
    public char   getSymbol() { return symbol; }
}

// ─────────────────────────────────────────────
//  LeaderboardEntry  (no longer Serializable)
// ─────────────────────────────────────────────
class LeaderboardEntry {
    String name;
    int wins, losses, draws;

    public LeaderboardEntry(String name) { this.name = name; }

    public int    getGames()  { return wins + losses + draws; }
    public double getWinPct() {
        if (getGames() == 0) return 0;
        return (wins * 100.0) / getGames();
    }
}

// ─────────────────────────────────────────────
//  Leaderboard  — SQLite-backed
//
//  Requires sqlite-jdbc on the classpath, e.g.:
//    https://github.com/xerial/sqlite-jdbc/releases
// ─────────────────────────────────────────────
class Leaderboard {
    private static final String DB_URL = "jdbc:sqlite:ttt_leaderboard.db";

    public Leaderboard() {
        initDB();
    }

    private Connection connect() throws SQLException {
        return DriverManager.getConnection(DB_URL);
    }

    private void initDB() {
        String sql = "CREATE TABLE IF NOT EXISTS leaderboard ("
                   + "name TEXT PRIMARY KEY,"
                   + "wins    INTEGER NOT NULL DEFAULT 0,"
                   + "losses  INTEGER NOT NULL DEFAULT 0,"
                   + "draws   INTEGER NOT NULL DEFAULT 0)";
        try (Connection c = connect(); Statement s = c.createStatement()) {
            s.execute(sql);
        } catch (SQLException ex) {
            ex.printStackTrace();
        }
    }

    /** Inserts player row if absent, then increments the given column. */
    private void increment(String name, String col) {
        String upsert = "INSERT INTO leaderboard(name,wins,losses,draws) "
                      + "VALUES(?,0,0,0) ON CONFLICT(name) DO NOTHING";
        String update = "UPDATE leaderboard SET " + col + "=" + col + "+1 WHERE name=?";
        try (Connection c = connect()) {
            c.setAutoCommit(false);
            try (PreparedStatement ps1 = c.prepareStatement(upsert);
                 PreparedStatement ps2 = c.prepareStatement(update)) {
                ps1.setString(1, name); ps1.executeUpdate();
                ps2.setString(1, name); ps2.executeUpdate();
                c.commit();
            } catch (SQLException ex) {
                c.rollback();
                throw ex;
            }
        } catch (SQLException ex) {
            ex.printStackTrace();
        }
    }

    public void recordWin (String name) { increment(name, "wins");   }
    public void recordLoss(String name) { increment(name, "losses"); }
    public void recordDraw(String name) { increment(name, "draws");  }

    public List<LeaderboardEntry> getSorted() {
        List<LeaderboardEntry> list = new ArrayList<>();
        String sql = "SELECT name,wins,losses,draws FROM leaderboard "
                   + "ORDER BY wins DESC, "
                   + "CAST(wins*100.0/(wins+losses+draws+0.001) AS REAL) DESC";
        try (Connection c = connect();
             Statement  s = c.createStatement();
             ResultSet  rs = s.executeQuery(sql)) {
            while (rs.next()) {
                LeaderboardEntry e = new LeaderboardEntry(rs.getString("name"));
                e.wins   = rs.getInt("wins");
                e.losses = rs.getInt("losses");
                e.draws  = rs.getInt("draws");
                list.add(e);
            }
        } catch (SQLException ex) {
            ex.printStackTrace();
        }
        return list;
    }

    public void reset() {
        try (Connection c = connect(); Statement s = c.createStatement()) {
            s.execute("DELETE FROM leaderboard");
        } catch (SQLException ex) {
            ex.printStackTrace();
        }
    }
}

// ─────────────────────────────────────────────
//  Board
// ─────────────────────────────────────────────
class Board {
    public static final int SIZE = 3;
    private char[][] grid = new char[SIZE][SIZE];

    public Board() { reset(); }

    public void reset() {
        for (char[] row : grid) Arrays.fill(row, ' ');
    }

    public boolean placeSymbol(int r, int c, char sym) {
        if (r < 0 || r >= SIZE || c < 0 || c >= SIZE || grid[r][c] != ' ') return false;
        grid[r][c] = sym;
        return true;
    }

    public boolean isFull() {
        for (char[] row : grid)
            for (char ch : row)
                if (ch == ' ') return false;
        return true;
    }

    public char getCell(int r, int c) { return grid[r][c]; }

    public List<int[]> getWinningCells(char sym) {
        // rows
        for (int i = 0; i < SIZE; i++) {
            if (grid[i][0]==sym && grid[i][1]==sym && grid[i][2]==sym) {
                List<int[]> w = new ArrayList<>();
                w.add(new int[]{i,0}); w.add(new int[]{i,1}); w.add(new int[]{i,2}); return w;
            }
        }
        // cols
        for (int i = 0; i < SIZE; i++) {
            if (grid[0][i]==sym && grid[1][i]==sym && grid[2][i]==sym) {
                List<int[]> w = new ArrayList<>();
                w.add(new int[]{0,i}); w.add(new int[]{1,i}); w.add(new int[]{2,i}); return w;
            }
        }
        // diagonals
        if (grid[0][0]==sym && grid[1][1]==sym && grid[2][2]==sym) {
            List<int[]> w = new ArrayList<>();
            w.add(new int[]{0,0}); w.add(new int[]{1,1}); w.add(new int[]{2,2}); return w;
        }
        if (grid[0][2]==sym && grid[1][1]==sym && grid[2][0]==sym) {
            List<int[]> w = new ArrayList<>();
            w.add(new int[]{0,2}); w.add(new int[]{1,1}); w.add(new int[]{2,0}); return w;
        }
        return null;
    }

    public List<int[]> getEmptyCells() {
        List<int[]> empty = new ArrayList<>();
        for (int i = 0; i < SIZE; i++)
            for (int j = 0; j < SIZE; j++)
                if (grid[i][j] == ' ') empty.add(new int[]{i, j});
        return empty;
    }

    /** Deep copy for AI simulation */
    public Board copy() {
        Board b = new Board();
        for (int i = 0; i < SIZE; i++) b.grid[i] = grid[i].clone();
        return b;
    }
}

// ─────────────────────────────────────────────
//  AI  (Minimax + alpha-beta, depth hint for Easy/Med)
// ─────────────────────────────────────────────
class AI {
    public enum Difficulty { EASY, MEDIUM, HARD }

    private final char aiSym, humanSym;
    private final Difficulty diff;
    private final Random rng = new Random();

    public AI(char aiSym, char humanSym, Difficulty diff) {
        this.aiSym    = aiSym;
        this.humanSym = humanSym;
        this.diff     = diff;
    }

    /** Returns [row, col] for the AI's best move. */
    public int[] getBestMove(Board board) {
        List<int[]> empty = board.getEmptyCells();
        if (empty.isEmpty()) return null;

        // Random-move shortcut for lower difficulties
        switch (diff) {
            case EASY:   if (rng.nextDouble() < 0.70) return empty.get(rng.nextInt(empty.size())); break;
            case MEDIUM: if (rng.nextDouble() < 0.30) return empty.get(rng.nextInt(empty.size())); break;
            default: break;
        }

        int bestScore = Integer.MIN_VALUE;
        int[] bestMove = empty.get(0);
        for (int[] cell : empty) {
            Board copy = board.copy();
            copy.placeSymbol(cell[0], cell[1], aiSym);
            int score = minimax(copy, false, 0, Integer.MIN_VALUE, Integer.MAX_VALUE);
            if (score > bestScore) { bestScore = score; bestMove = cell; }
        }
        return bestMove;
    }

    private int minimax(Board b, boolean isMax, int depth, int alpha, int beta) {
        if (b.getWinningCells(aiSym)    != null) return 10 - depth;
        if (b.getWinningCells(humanSym) != null) return depth - 10;
        if (b.isFull()) return 0;

        if (isMax) {
            int best = Integer.MIN_VALUE;
            for (int[] c : b.getEmptyCells()) {
                Board copy = b.copy(); copy.placeSymbol(c[0], c[1], aiSym);
                best  = Math.max(best, minimax(copy, false, depth+1, alpha, beta));
                alpha = Math.max(alpha, best);
                if (beta <= alpha) break;
            }
            return best;
        } else {
            int best = Integer.MAX_VALUE;
            for (int[] c : b.getEmptyCells()) {
                Board copy = b.copy(); copy.placeSymbol(c[0], c[1], humanSym);
                best = Math.min(best, minimax(copy, true, depth+1, alpha, beta));
                beta = Math.min(beta, best);
                if (beta <= alpha) break;
            }
            return best;
        }
    }
}

// ─────────────────────────────────────────────
//  GameSettings
// ─────────────────────────────────────────────
class GameSettings {
    public enum Mode  { PVP, PVC }
    public enum Theme { DARK, LIGHT, OCEAN }

    private String       player1Name   = "Player 1";
    private String       player2Name   = "Player 2";
    private char         player1Symbol = 'X';
    private char         player2Symbol = 'O';
    private char         startingSymbol = 'X';
    private Mode         mode          = Mode.PVP;
    private AI.Difficulty aiDiff       = AI.Difficulty.MEDIUM;
    private Theme        theme         = Theme.DARK;

    public String        getPlayer1Name()       { return player1Name; }
    public void          setPlayer1Name(String n){ player1Name = n; }
    public String        getPlayer2Name()       { return player2Name; }
    public void          setPlayer2Name(String n){ player2Name = n; }
    public char          getPlayer1Symbol()     { return player1Symbol; }
    public void          setPlayer1Symbol(char c){ player1Symbol = c; }
    public char          getPlayer2Symbol()     { return player2Symbol; }
    public void          setPlayer2Symbol(char c){ player2Symbol = c; }
    public char          getStartingSymbol()    { return startingSymbol; }
    public void          setStartingSymbol(char c){ startingSymbol = c; }
    public Mode          getMode()              { return mode; }
    public void          setMode(Mode m)        { mode = m; }
    public AI.Difficulty getAiDiff()            { return aiDiff; }
    public void          setAiDiff(AI.Difficulty d){ aiDiff = d; }
    public Theme         getTheme()             { return theme; }
    public void          setTheme(Theme t)      { theme = t; }
}

// ─────────────────────────────────────────────
//  Theme palette
// ─────────────────────────────────────────────
class Palette {
    final Color bg, panel, button, buttonHover, textPrimary, textSecondary,
                xColor, oColor, winColor, scoreCard;

    Palette(GameSettings.Theme t) {
        switch (t) {
            case LIGHT:
                bg            = new Color(240,240,245);
                panel         = new Color(255,255,255);
                button        = new Color(250,250,250);
                buttonHover   = new Color(220,230,255);
                textPrimary   = new Color(30,30,30);
                textSecondary = new Color(100,100,100);
                xColor        = new Color(41,128,185);
                oColor        = new Color(192,57,43);
                winColor      = new Color(39,174,96);
                scoreCard     = new Color(230,240,255);
                break;
            case OCEAN:
                bg            = new Color(10,30,60);
                panel         = new Color(15,45,85);
                button        = new Color(20,55,100);
                buttonHover   = new Color(0,90,150);
                textPrimary   = new Color(200,230,255);
                textSecondary = new Color(120,180,220);
                xColor        = new Color(0,200,255);
                oColor        = new Color(255,120,50);
                winColor      = new Color(0,230,130);
                scoreCard     = new Color(5,35,75);
                break;
            default: // DARK
                bg            = new Color(28,28,35);
                panel         = new Color(38,38,50);
                button        = new Color(50,50,65);
                buttonHover   = new Color(65,65,90);
                textPrimary   = new Color(240,240,255);
                textSecondary = new Color(160,160,190);
                xColor        = new Color(90,180,255);
                oColor        = new Color(255,100,100);
                winColor      = new Color(80,220,120);
                scoreCard     = new Color(33,33,45);
        }
    }
}

// ─────────────────────────────────────────────
//  Main GUI
// ─────────────────────────────────────────────
public class TicTacToeGUI extends JFrame {

    // Game state
    private Board        board;
    private Player       playerX, playerO, currentPlayer;
    /**
     * BUG FIX: track which Player object is the AI instead of always
     * assuming playerO is the AI — Player 2 can choose 'X' or 'O'.
     */
    private Player       aiPlayer;
    private GameSettings settings;
    private Palette      palette;
    private AI           ai;
    private boolean      gameOver = false;

    // Session scores
    private int scoreX = 0, scoreO = 0, scoreDraw = 0;

    // Leaderboard
    private final Leaderboard leaderboard = new Leaderboard();

    // UI components
    private JButton[][] buttons      = new JButton[3][3];
    private JLabel      statusLabel;
    private JLabel      scoreXLabel, scoreOLabel, scoreDrawLabel;
    private JPanel      boardPanel;

    // ── constructor ──────────────────────────
    public TicTacToeGUI(GameSettings settings) {
        this.settings = settings;
        this.palette  = new Palette(settings.getTheme());
        board         = new Board();
        createPlayers();
        buildUI();
        buildMenuBar();
    }

    // ── player setup ─────────────────────────
    private void createPlayers() {
        // playerX / playerO are always symbol-keyed;
        // we resolve which *name* belongs to which symbol.
        playerX = new Player(
            settings.getPlayer1Symbol() == 'X'
                ? settings.getPlayer1Name()
                : settings.getPlayer2Name(), 'X');
        playerO = new Player(
            settings.getPlayer1Symbol() == 'O'
                ? settings.getPlayer1Name()
                : settings.getPlayer2Name(), 'O');

        currentPlayer = (settings.getStartingSymbol() == 'X') ? playerX : playerO;

        if (settings.getMode() == GameSettings.Mode.PVC) {
            // BUG FIX: AI is always Player 2; determine its symbol correctly.
            char aiSym    = settings.getPlayer2Symbol();
            char humanSym = settings.getPlayer1Symbol();
            aiPlayer = (aiSym == 'X') ? playerX : playerO;
            ai = new AI(aiSym, humanSym, settings.getAiDiff());
        } else {
            aiPlayer = null;
            ai       = null;
        }
    }

    // ── UI ───────────────────────────────────
    private void buildUI() {
        setTitle("Tic Tac Toe  ★");
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setLayout(new BorderLayout(0, 0));
        getContentPane().setBackground(palette.bg);
        add(buildHeader(), BorderLayout.NORTH);
        add(buildBoard(),  BorderLayout.CENTER);
        add(buildFooter(), BorderLayout.SOUTH);
        setSize(480, 560);
        setMinimumSize(new Dimension(400, 500));
        setLocationRelativeTo(null);
        setVisible(true);
    }

    private JPanel buildHeader() {
        JPanel wrap = new JPanel(new BorderLayout(0, 8));
        wrap.setBackground(palette.bg);
        wrap.setBorder(new EmptyBorder(16, 16, 8, 16));

        JLabel title = new JLabel(
            "<html><span style='letter-spacing:4px'>TIC &nbsp; TAC &nbsp; TOE</span></html>",
            SwingConstants.CENTER);
        title.setFont(new Font("SansSerif", Font.BOLD, 15));
        title.setForeground(palette.textSecondary);
        wrap.add(title, BorderLayout.NORTH);

        statusLabel = new JLabel("", SwingConstants.CENTER);
        statusLabel.setFont(new Font("SansSerif", Font.BOLD, 20));
        statusLabel.setForeground(palette.textPrimary);
        updateStatus();
        wrap.add(statusLabel, BorderLayout.CENTER);

        wrap.add(buildScoreRow(), BorderLayout.SOUTH);
        return wrap;
    }

    private JPanel buildScoreRow() {
        JPanel row = new JPanel(new GridLayout(1, 3, 8, 0));
        row.setBackground(palette.bg);
        scoreXLabel    = makeScoreCard(playerX.getName(), "0", palette.xColor);
        scoreDrawLabel = makeScoreCard("Draws",            "0", palette.textSecondary);
        scoreOLabel    = makeScoreCard(playerO.getName(), "0", palette.oColor);
        row.add(scoreXLabel);
        row.add(scoreDrawLabel);
        row.add(scoreOLabel);
        return row;
    }

    private JLabel makeScoreCard(String name, String score, Color accent) {
        JLabel lbl = new JLabel(
            "<html><center><span style='font-size:9px;color:gray'>" + name
            + "</span><br><b style='font-size:20px;color:" + toHex(accent) + "'>"
            + score + "</b></center></html>", SwingConstants.CENTER);
        lbl.setBackground(palette.scoreCard);
        lbl.setOpaque(true);
        lbl.setBorder(BorderFactory.createCompoundBorder(
            new LineBorder(accent.darker(), 1, true),
            new EmptyBorder(6, 4, 6, 4)));
        return lbl;
    }

    private void refreshScoreCards() {
        refreshCard(scoreXLabel,    playerX.getName(), String.valueOf(scoreX),    palette.xColor);
        refreshCard(scoreOLabel,    playerO.getName(), String.valueOf(scoreO),    palette.oColor);
        refreshCard(scoreDrawLabel, "Draws",           String.valueOf(scoreDraw), palette.textSecondary);
    }

    private void refreshCard(JLabel lbl, String name, String score, Color accent) {
        lbl.setText("<html><center><span style='font-size:9px;color:gray'>" + name
            + "</span><br><b style='font-size:20px;color:" + toHex(accent) + "'>"
            + score + "</b></center></html>");
        lbl.setBorder(BorderFactory.createCompoundBorder(
            new LineBorder(accent.darker(), 1, true),
            new EmptyBorder(6, 4, 6, 4)));
    }

    private JPanel buildBoard() {
        boardPanel = new JPanel(new GridLayout(3, 3, 6, 6));
        boardPanel.setBackground(palette.bg);
        boardPanel.setBorder(new EmptyBorder(12, 16, 12, 16));

        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) {
                JButton btn = new JButton();
                btn.setFont(new Font("SansSerif", Font.BOLD, 56));
                btn.setFocusPainted(false);
                btn.setBackground(palette.button);
                btn.setForeground(palette.textPrimary);
                btn.setBorderPainted(false);
                btn.setOpaque(true);
                btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

                final int r = i, c = j;
                btn.addMouseListener(new MouseAdapter() {
                    public void mouseEntered(MouseEvent e) {
                        if (btn.isEnabled() && btn.getText().isEmpty())
                            btn.setBackground(palette.buttonHover);
                    }
                    public void mouseExited(MouseEvent e) {
                        if (btn.getText().isEmpty())
                            btn.setBackground(palette.button);
                    }
                });
                btn.addActionListener(e -> handleClick(r, c));
                buttons[i][j] = btn;
                boardPanel.add(btn);
            }
        }
        return boardPanel;
    }

    private JPanel buildFooter() {
        JPanel footer = new JPanel(new FlowLayout(FlowLayout.CENTER, 10, 10));
        footer.setBackground(palette.bg);

        JButton restart = makeBtn("↺  New Game");
        restart.addActionListener(e -> restartGame());

        JButton lbBtn = makeBtn("🏆  Leaderboard");
        lbBtn.addActionListener(e -> showLeaderboard());

        footer.add(restart);
        footer.add(lbBtn);
        return footer;
    }

    private JButton makeBtn(String text) {
        JButton b = new JButton(text);
        b.setFont(new Font("SansSerif", Font.PLAIN, 14));
        b.setBackground(palette.panel);
        b.setForeground(palette.textPrimary);
        b.setFocusPainted(false);
        b.setBorder(BorderFactory.createCompoundBorder(
            new LineBorder(palette.buttonHover, 1, true),
            new EmptyBorder(6, 16, 6, 16)));
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return b;
    }

    // ── Menu bar ─────────────────────────────
    private void buildMenuBar() {
        JMenuBar bar = new JMenuBar();
        bar.setBackground(palette.panel);

        JMenu gameMenu = new JMenu("Game");
        styleMenu(gameMenu);
        addItem(gameMenu, "New Game",    e -> restartGame());
        addItem(gameMenu, "Settings",    e -> showSettings());
        addItem(gameMenu, "Leaderboard", e -> showLeaderboard());
        gameMenu.addSeparator();
        addItem(gameMenu, "Exit",        e -> System.exit(0));

        JMenu helpMenu = new JMenu("Help");
        styleMenu(helpMenu);
        addItem(helpMenu, "About", e -> JOptionPane.showMessageDialog(this,
            "Tic Tac Toe  ★\n\nFeatures:\n• Player vs Player\n• Player vs AI (Easy / Medium / Hard)\n"
            + "• Leaderboard (SQLite-backed)\n• Session score tracking\n• Dark / Light / Ocean themes\n\nBuilt with Java Swing",
            "About", JOptionPane.INFORMATION_MESSAGE));

        bar.add(gameMenu);
        bar.add(helpMenu);
        setJMenuBar(bar);
    }

    private void styleMenu(JMenu m) {
        m.setForeground(palette.textPrimary);
        m.setFont(new Font("SansSerif", Font.PLAIN, 14));
    }

    private void addItem(JMenu m, String label, ActionListener a) {
        JMenuItem item = new JMenuItem(label);
        item.addActionListener(a);
        m.add(item);
    }

    // ── Game logic ───────────────────────────
    private void handleClick(int r, int c) {
        // BUG FIX: also guard against clicks during AI's turn
        if (gameOver) return;
        if (ai != null && currentPlayer == aiPlayer) return;
        if (!buttons[r][c].isEnabled() || !buttons[r][c].getText().isEmpty()) return;
        makeMove(r, c, currentPlayer.getSymbol());
    }

    private void makeMove(int r, int c, char sym) {
        board.placeSymbol(r, c, sym);
        JButton btn = buttons[r][c];
        btn.setText(String.valueOf(sym));
        btn.setForeground(sym == 'X' ? palette.xColor : palette.oColor);
        btn.setEnabled(false);

        List<int[]> win = board.getWinningCells(sym);
        if (win != null) {
            for (int[] cell : win)
                buttons[cell[0]][cell[1]].setBackground(palette.winColor);
            gameOver = true;
            disableAll();
            statusLabel.setText("🎉  " + currentPlayer.getName() + " wins!");

            if (sym == 'X') scoreX++; else scoreO++;

            // Leaderboard recording
            if (settings.getMode() == GameSettings.Mode.PVP) {
                leaderboard.recordWin(currentPlayer.getName());
                leaderboard.recordLoss(
                    (currentPlayer == playerX ? playerO : playerX).getName());
            } else {
                // BUG FIX: use aiPlayer reference, not hardcoded playerO
                Player humanPlayer = (aiPlayer == playerX) ? playerO : playerX;
                if (currentPlayer == aiPlayer) {
                    leaderboard.recordLoss(humanPlayer.getName());
                } else {
                    leaderboard.recordWin(humanPlayer.getName());
                }
            }
            refreshScoreCards();

        } else if (board.isFull()) {
            gameOver = true;
            disableAll();
            statusLabel.setText("🤝  It's a draw!");
            scoreDraw++;

            if (settings.getMode() == GameSettings.Mode.PVP) {
                leaderboard.recordDraw(playerX.getName());
                leaderboard.recordDraw(playerO.getName());
            } else {
                // BUG FIX: record draw for the human player only
                Player humanPlayer = (aiPlayer == playerX) ? playerO : playerX;
                leaderboard.recordDraw(humanPlayer.getName());
            }
            refreshScoreCards();

        } else {
            currentPlayer = (currentPlayer == playerX) ? playerO : playerX;
            updateStatus();

            // BUG FIX: check against aiPlayer, not hardcoded playerO
            if (!gameOver && ai != null && currentPlayer == aiPlayer) {
                scheduleAiMove();
            }
        }
    }

    private void scheduleAiMove() {
        disableAll();
        statusLabel.setText("🤖  AI is thinking...");
        javax.swing.Timer t = new javax.swing.Timer(400, e -> {
            int[] move = ai.getBestMove(board);
            // BUG FIX: use aiPlayer.getSymbol(), not hardcoded playerO.getSymbol()
            if (move != null) makeMove(move[0], move[1], aiPlayer.getSymbol());
            if (!gameOver) enableEmpty();
        });
        t.setRepeats(false);
        t.start();
    }

    private void updateStatus() {
        String name = currentPlayer.getName();
        char   sym  = currentPlayer.getSymbol();
        Color  c    = (sym == 'X') ? palette.xColor : palette.oColor;
        statusLabel.setText(
            "<html><span style='color:" + toHex(c) + "'>" + name + "</span>'s turn</html>");
    }

    private void disableAll() {
        for (JButton[] row : buttons) for (JButton b : row) b.setEnabled(false);
    }

    private void enableEmpty() {
        for (int i = 0; i < 3; i++)
            for (int j = 0; j < 3; j++)
                if (board.getCell(i, j) == ' ') buttons[i][j].setEnabled(true);
    }

    private void restartGame() {
        board.reset();
        gameOver      = false;
        currentPlayer = (settings.getStartingSymbol() == 'X') ? playerX : playerO;
        updateStatus();
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) {
                buttons[i][j].setText("");
                buttons[i][j].setEnabled(true);
                buttons[i][j].setBackground(palette.button);
                buttons[i][j].setForeground(palette.textPrimary);
            }
        }
        // BUG FIX: check aiPlayer, not hardcoded playerO
        if (ai != null && currentPlayer == aiPlayer) scheduleAiMove();
    }

    // ── Settings dialog ───────────────────────
    private void showSettings() {
        SettingsDialog dlg = new SettingsDialog(this, settings, palette);
        dlg.setVisible(true);
        if (dlg.isConfirmed()) {
            settings = dlg.getUpdatedSettings();
            palette  = new Palette(settings.getTheme());
            createPlayers();
            scoreX = scoreO = scoreDraw = 0;
            getContentPane().removeAll();
            buildUI();
            buildMenuBar();
            revalidate(); repaint();
            restartGame();
        }
    }

    // ── Leaderboard dialog ────────────────────
    private void showLeaderboard() {
        JDialog dlg = new JDialog(this, "🏆  Leaderboard", true);
        dlg.setLayout(new BorderLayout(10, 10));
        dlg.getContentPane().setBackground(palette.bg);

        String[] cols = {"Rank", "Player", "Wins", "Losses", "Draws", "Games", "Win %"};
        List<LeaderboardEntry> sorted = leaderboard.getSorted();
        Object[][] data = new Object[sorted.size()][7];
        for (int i = 0; i < sorted.size(); i++) {
            LeaderboardEntry e = sorted.get(i);
            data[i] = new Object[]{
                i + 1, e.name, e.wins, e.losses, e.draws,
                e.getGames(), String.format("%.1f%%", e.getWinPct())
            };
        }
        DefaultTableModel model = new DefaultTableModel(data, cols) {
            public boolean isCellEditable(int r, int c) { return false; }
        };
        JTable table = new JTable(model);
        table.setBackground(palette.panel);
        table.setForeground(palette.textPrimary);
        table.setGridColor(palette.buttonHover);
        table.setRowHeight(28);
        table.setFont(new Font("SansSerif", Font.PLAIN, 13));
        table.getTableHeader().setBackground(palette.scoreCard);
        table.getTableHeader().setForeground(palette.textPrimary);
        table.getTableHeader().setFont(new Font("SansSerif", Font.BOLD, 13));
        table.setSelectionBackground(palette.buttonHover);

        table.setDefaultRenderer(Object.class, new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(
                    JTable t, Object v, boolean sel, boolean foc, int row, int col) {
                super.getTableCellRendererComponent(t, v, sel, foc, row, col);
                setHorizontalAlignment(col == 1 ? LEFT : CENTER);
                setBackground(row == 0 ? new Color(180, 150, 20, 60)
                    : row % 2 == 0 ? palette.panel : palette.scoreCard);
                setForeground(palette.textPrimary);
                return this;
            }
        });

        JScrollPane scroll = new JScrollPane(table);
        scroll.setBorder(new EmptyBorder(0, 0, 0, 0));
        scroll.getViewport().setBackground(palette.panel);

        JLabel heading = new JLabel("All-Time Leaderboard", SwingConstants.CENTER);
        heading.setFont(new Font("SansSerif", Font.BOLD, 18));
        heading.setForeground(palette.textPrimary);
        heading.setBorder(new EmptyBorder(12, 0, 4, 0));

        JPanel btnRow = new JPanel(new FlowLayout(FlowLayout.CENTER, 10, 8));
        btnRow.setBackground(palette.bg);

        JButton resetBtn = makeBtn("Reset Leaderboard");
        resetBtn.addActionListener(e -> {
            int choice = JOptionPane.showConfirmDialog(dlg,
                "Are you sure you want to reset the leaderboard?",
                "Confirm Reset", JOptionPane.YES_NO_OPTION);
            if (choice == JOptionPane.YES_OPTION) {
                leaderboard.reset();
                dlg.dispose();
                showLeaderboard();
            }
        });
        JButton closeBtn = makeBtn("Close");
        closeBtn.addActionListener(e -> dlg.dispose());

        btnRow.add(resetBtn);
        btnRow.add(closeBtn);

        dlg.add(heading, BorderLayout.NORTH);
        dlg.add(scroll,  BorderLayout.CENTER);
        dlg.add(btnRow,  BorderLayout.SOUTH);
        dlg.setSize(520, 360);
        dlg.setLocationRelativeTo(this);
        dlg.setVisible(true);
    }

    // ── Helpers ───────────────────────────────
    private static String toHex(Color c) {
        return String.format("#%02x%02x%02x", c.getRed(), c.getGreen(), c.getBlue());
    }

    // ── Entry point ───────────────────────────
    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            GameSettings s   = new GameSettings();
            SettingsDialog dlg = new SettingsDialog(null, s, new Palette(s.getTheme()));
            dlg.setVisible(true);
            if (dlg.isConfirmed()) new TicTacToeGUI(dlg.getUpdatedSettings());
            else System.exit(0);
        });
    }
}

// ─────────────────────────────────────────────
//  SettingsDialog
// ─────────────────────────────────────────────
class SettingsDialog extends JDialog {

    private JTextField        p1Field, p2Field;
    private JComboBox<String> p1SymBox, p2SymBox, starterBox, modeBox, diffBox, themeBox;
    private boolean           confirmed = false;
    private GameSettings      settings;
    private Palette           palette;

    public SettingsDialog(JFrame parent, GameSettings init, Palette pal) {
        super(parent, "⚙  Settings", true);
        this.settings = init;
        this.palette  = pal;
        buildUI();
        pack();
        setResizable(false);
        setLocationRelativeTo(parent);
    }

    private void buildUI() {
        getContentPane().setBackground(palette.bg);
        setLayout(new BorderLayout(10, 10));

        JPanel form = new JPanel(new GridBagLayout());
        form.setBackground(palette.bg);
        form.setBorder(new EmptyBorder(12, 16, 4, 16));
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(5, 6, 5, 6);
        g.fill   = GridBagConstraints.HORIZONTAL;
        g.anchor = GridBagConstraints.WEST;
        int row = 0;

        // ── Game Mode
        addSection(form, g, row++, "— Game Mode —");

        g.gridx=0; g.gridy=row; form.add(label("Mode:"), g);
        g.gridx=1; modeBox = combo("Player vs Player", "Player vs Computer");
        modeBox.setSelectedIndex(settings.getMode() == GameSettings.Mode.PVC ? 1 : 0);
        form.add(modeBox, g); row++;

        g.gridx=0; g.gridy=row; form.add(label("AI Difficulty:"), g);
        g.gridx=1; diffBox = combo("Easy", "Medium", "Hard");
        diffBox.setSelectedIndex(settings.getAiDiff().ordinal());
        form.add(diffBox, g); row++;

        // ── Players
        addSection(form, g, row++, "— Players —");

        g.gridx=0; g.gridy=row; form.add(label("Player 1 Name:"), g);
        g.gridx=1; p1Field = field(settings.getPlayer1Name()); form.add(p1Field, g); row++;

        g.gridx=0; g.gridy=row; form.add(label("Player 1 Symbol:"), g);
        g.gridx=1; p1SymBox = combo("X", "O");
        p1SymBox.setSelectedItem(String.valueOf(settings.getPlayer1Symbol()));
        form.add(p1SymBox, g); row++;

        g.gridx=0; g.gridy=row; form.add(label("Player 2 / AI Name:"), g);
        g.gridx=1; p2Field = field(settings.getPlayer2Name()); form.add(p2Field, g); row++;

        g.gridx=0; g.gridy=row; form.add(label("Player 2 Symbol:"), g);
        g.gridx=1; p2SymBox = combo("X", "O");
        p2SymBox.setSelectedItem(String.valueOf(settings.getPlayer2Symbol()));
        form.add(p2SymBox, g); row++;

        // BUG FIX: auto-sync P2 symbol when P1 changes, preventing silent same-symbol selection
        p1SymBox.addActionListener(e -> {
            String chosen = (String) p1SymBox.getSelectedItem();
            p2SymBox.setSelectedItem(chosen.equals("X") ? "O" : "X");
        });
        p2SymBox.addActionListener(e -> {
            String chosen = (String) p2SymBox.getSelectedItem();
            p1SymBox.setSelectedItem(chosen.equals("X") ? "O" : "X");
        });

        g.gridx=0; g.gridy=row; form.add(label("Starts First:"), g);
        g.gridx=1; starterBox = combo("Player 1", "Player 2");
        starterBox.setSelectedIndex(
            settings.getStartingSymbol() == settings.getPlayer1Symbol() ? 0 : 1);
        form.add(starterBox, g); row++;

        // ── Appearance
        addSection(form, g, row++, "— Appearance —");

        g.gridx=0; g.gridy=row; form.add(label("Theme:"), g);
        g.gridx=1; themeBox = combo("Dark", "Light", "Ocean");
        themeBox.setSelectedIndex(settings.getTheme().ordinal());
        form.add(themeBox, g);

        add(form, BorderLayout.CENTER);

        // ── Buttons
        JPanel btns = new JPanel(new FlowLayout(FlowLayout.CENTER, 10, 10));
        btns.setBackground(palette.bg);

        JButton ok = styledBtn("  Start Game  ", palette.winColor.darker());
        ok.addActionListener(e -> onOK());

        JButton cancel = styledBtn("  Cancel  ", palette.oColor.darker());
        cancel.addActionListener(e -> { confirmed = false; dispose(); });

        btns.add(ok); btns.add(cancel);
        add(btns, BorderLayout.SOUTH);
    }

    private void onOK() {
        String p1 = p1Field.getText().trim();
        String p2 = p2Field.getText().trim();
        if (p1.isEmpty() || p2.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Player names cannot be empty.",
                "Error", JOptionPane.ERROR_MESSAGE);
            return;
        }
        char s1 = p1SymBox.getSelectedItem().toString().charAt(0);
        char s2 = p2SymBox.getSelectedItem().toString().charAt(0);
        if (s1 == s2) {
            JOptionPane.showMessageDialog(this, "Symbols must be different.",
                "Error", JOptionPane.ERROR_MESSAGE);
            return;
        }
        settings.setPlayer1Name(p1);
        settings.setPlayer2Name(p2);
        settings.setPlayer1Symbol(s1);
        settings.setPlayer2Symbol(s2);
        settings.setStartingSymbol(starterBox.getSelectedIndex() == 0 ? s1 : s2);
        settings.setMode(modeBox.getSelectedIndex() == 0
            ? GameSettings.Mode.PVP : GameSettings.Mode.PVC);
        settings.setAiDiff(AI.Difficulty.values()[diffBox.getSelectedIndex()]);
        settings.setTheme(GameSettings.Theme.values()[themeBox.getSelectedIndex()]);
        confirmed = true;
        dispose();
    }

    private void addSection(JPanel p, GridBagConstraints g, int row, String text) {
        g.gridx = 0; g.gridy = row; g.gridwidth = 2;
        JLabel lbl = new JLabel(text);
        lbl.setFont(new Font("SansSerif", Font.BOLD, 11));
        lbl.setForeground(palette.textSecondary);
        lbl.setBorder(new EmptyBorder(8, 0, 0, 0));
        p.add(lbl, g);
        g.gridwidth = 1;
    }

    private JLabel label(String t) {
        JLabel l = new JLabel(t);
        l.setForeground(palette.textPrimary);
        l.setFont(new Font("SansSerif", Font.PLAIN, 13));
        return l;
    }

    private JTextField field(String text) {
        JTextField f = new JTextField(text, 14);
        f.setBackground(palette.panel);
        f.setForeground(palette.textPrimary);
        f.setCaretColor(palette.textPrimary);
        f.setBorder(BorderFactory.createCompoundBorder(
            new LineBorder(palette.buttonHover, 1),
            new EmptyBorder(3, 6, 3, 6)));
        return f;
    }

    private JComboBox<String> combo(String... items) {
        JComboBox<String> box = new JComboBox<>(items);
        box.setBackground(palette.panel);
        box.setForeground(palette.textPrimary);
        box.setFont(new Font("SansSerif", Font.PLAIN, 13));
        return box;
    }

    private JButton styledBtn(String text, Color accent) {
        JButton b = new JButton(text);
        b.setFont(new Font("SansSerif", Font.BOLD, 13));
        b.setBackground(accent);
        b.setForeground(Color.WHITE);
        b.setFocusPainted(false);
        b.setBorderPainted(false);
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return b;
    }

    public boolean      isConfirmed()        { return confirmed; }
    public GameSettings getUpdatedSettings() { return settings; }
}