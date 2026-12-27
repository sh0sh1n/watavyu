/*
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */
package com.sh0sh1n.watavyu;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import com.sh0sh1n.watavyu.conversion.ConversionCache;
import com.sh0sh1n.watavyu.util.MacOS;
import com.sh0sh1n.watavyu.util.Resources;
import com.sh0sh1n.watavyu.util.Settings;
import com.sh0sh1n.watavyu.views.AboutV;
import com.sh0sh1n.watavyu.views.AppIcon;
import com.sh0sh1n.watavyu.views.MainWindow;
import com.sh0sh1n.watavyu.views.WindowPlacement;
import com.sh0sh1n.watavyu.views.spreadsheet.SpreadSheetPanel;
import com.sh0sh1n.watavyu.views.spreadsheet.SpreadsheetTheme;
import com.sh0sh1n.watavyu.util.Dialogs;

import javax.swing.*;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;
import java.io.File;

/**
 * The application: starts the main window, opens files given to it, and quits. One is made, by {@link #main}, and
 * given to what needs it; nothing reaches it through a static field.
 */
public final class Watavyu {

    /** System property that makes window title bars follow the Mac's appearance, as the palette does. */
    static final String TITLE_BAR_APPEARANCE = "apple.awt.application.appearance";

    static {
        // AWT reads it when it starts, which is after this class loads.
        System.setProperty(TITLE_BAR_APPEARANCE, "system");
    }

    /** Logger for this class */
    private static Logger logger = LogManager.getLogger(Watavyu.class);

    /** The desired minimum initial width */
    private static final int INIT_MIN_X = 600;

    /** The desired minimum initial height */
    private static final int INIT_MIN_Y = 700;

    /** Settings key of the main window's bounds */
    private static final String MAIN_WINDOW = "main";

    static {
        logger.info("Working directory is: " + System.getProperty("user.dir"));
        logger.debug("Class path is: " + System.getProperty("java.class.path"));
        logger.debug("The java library path is: " + System.getProperty("java.library.path"));
    }

    /** The main window's frame. It exists before the window, which uses it while it is built. */
    private JFrame mainFrame;

    /** The main window: its tabs, menus and shortcuts. */
    private MainWindow window;

    /** This application is ready to open a file; macOS asks it to open files from its own thread. */
    private volatile boolean readyToOpenFile;

    /** File path from the command line */
    private String commandLineFile;

    Watavyu() {
    }

    /**
     * Main method launching the application
     *
     * @param args The command line arguments passed to Watavyu. The first, if any, is a file to open.
     */
    public static void main(final String[] args) {
        SwingUtilities.invokeLater(() -> new Watavyu().start(args));
    }

    /** Returns the main window. */
    public MainWindow getWindow() {
        return window;
    }

    /**
     * Sets the main window without starting the application, as tests do.
     *
     * @param window the main window
     */
    void setWindow(final MainWindow window) {
        this.window = window;
    }

    public void setCommandLineFile(String commandLineFile) {
        logger.info("Command line file set to " + commandLineFile);
        this.commandLineFile = commandLineFile;
    }

    /**
     * Returns the main window's frame.
     */
    public JFrame getMainFrame() {
        return mainFrame;
    }

    /**
     * Action for showing the about window.
     */
    public void showAboutWindow() {
        WindowPlacement.show(new AboutV(mainFrame, false));
    }

    /**
     * Asks about each spreadsheet's unsaved changes before quitting. Once the user has saved or discarded them all,
     * each spreadsheet's autosave is deleted, as its work is safe or knowingly let go; the caller then quits.
     *
     * @return whether to quit: false if the user cancelled or a save did not happen, which leaves every autosave
     */
    public boolean safeQuit() {
        List<SpreadSheetPanel> spreadsheets = new ArrayList<>();
        for (Component tab : window.getTabbedPane().getComponents()) {
            if (tab instanceof SpreadSheetPanel spreadSheetPanel) {
                spreadsheets.add(spreadSheetPanel);
            }
        }
        if (!mayClose(spreadsheets, "UnsavedDialog.message")) {
            return false;
        }
        spreadsheets.forEach(spreadsheet -> spreadsheet.getProjectController().close());
        return true;
    }

    /**
     * Function to check whether or not it is OK to close this tab
     */
    public boolean safeQuit(Component tab) {
        return mayClose(List.of((SpreadSheetPanel) tab), "UnsavedDialog.tabmessage");
    }

    /**
     * Asks about each spreadsheet with unsaved changes whether to save it, discard its changes or cancel.
     *
     * @param spreadsheets the spreadsheets to close
     * @param message      the resource key of the question
     * @return whether they may close: false if the user cancelled or a save did not happen
     */
    private boolean mayClose(final List<SpreadSheetPanel> spreadsheets, final String message) {
        Resources resourceMap = Resources.of(Watavyu.class);
        String saveOption = "Save";
        String discardOption = "Don't save";
        String[] options = MacOS.getOptions(saveOption, discardOption, Dialogs.CANCEL);
        return UnsavedWork.mayClose(spreadsheets, spreadsheet -> spreadsheet.getProjectController().isChanged(),
            spreadsheet -> {
                window.getTabbedPane().setSelectedComponent(spreadsheet);
                String projectName = spreadsheet.getProjectController().getProjectName();
                if (projectName == null) {
                    projectName = spreadsheet.getDataStore().getName();
                }
                int selected = JOptionPane.showOptionDialog(mainFrame,
                    resourceMap.getString(message, projectName),
                    resourceMap.getString("UnsavedDialog.title"),
                    JOptionPane.YES_NO_CANCEL_OPTION, JOptionPane.QUESTION_MESSAGE,
                    null, options, saveOption);
                return UnsavedWork.choice(selected, options, saveOption, discardOption);
            },
            spreadsheet -> window.save());
    }

    /**
     * Creates and shows the main window, then opens the file given on the command line.
     */
    private void start(final String[] args) {
        AppIcon.install();
        MacOS.turnOffPressAndHoldInBackground();
        ConversionCache.ofUser().removeUnusedInBackground();
        SpreadsheetTheme.installLookAndFeel();
        mainFrame = new JFrame();
        SpreadsheetTheme.setMonospacedValues(Settings.get().isMonospacedValues());
        logger.info("Palette: " + SpreadsheetTheme.PALETTE.name());
        MacOS.loadCompileHandler(this);
        if (args.length > 0) {
            commandLineFile = args[0];
        }

        window = new MainWindow(this, mainFrame);
        if (!WindowPlacement.restoreAndTrack(mainFrame, MAIN_WINDOW, true)) {
            mainFrame.pack();
            mainFrame.setSize(Math.max(mainFrame.getWidth(), INIT_MIN_X), Math.max(mainFrame.getHeight(), INIT_MIN_Y));
            mainFrame.setLocationRelativeTo(null);
        }
        mainFrame.setVisible(true);

        window.startFirstSpreadsheet();
        window.recoverAutosaves();
        ready();
    }

    /** Returns whether the application is ready to open a file, as it is once its window and settings are up. */
    public boolean isReadyToOpenFile() {
        return readyToOpenFile;
    }

    private void ready() {
        readyToOpenFile = true;
        if (commandLineFile != null) {
            window.openExternalFile(new File(commandLineFile));
            commandLineFile = null;
        }
    }

    /**
     * Quits, after asking about unsaved changes. Does nothing if the user cancels.
     */
    public void exit() {
        if (safeQuit()) {
            shutdown();
            System.exit(0);
        }
    }

    /**
     * Clean up after ourselves.
     */
    public void shutdown() {
        logger.info("Saving settings.");
        Settings.get().save();
    }
}
