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
package com.sh0sh1n.watavyu.playback.javafx;

import javafx.application.Platform;
import javafx.embed.swing.JFXPanel;
import javafx.scene.Scene;
import javafx.scene.layout.StackPane;
import javafx.scene.media.MediaPlayer;
import javafx.scene.media.MediaView;
import javafx.scene.paint.Color;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import com.sh0sh1n.watavyu.models.Identifier;
import com.sh0sh1n.watavyu.util.ClockTimer;
import com.sh0sh1n.watavyu.playback.StreamViewerDialog;

import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Frame;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.io.File;

/**
 * A Swing video window showing an OpenJFX {@link MediaView} through a {@link JFXPanel}.
 * Construct on the Swing EDT with an engine that is already ready; see {@link JavaFxVideoPlugin}.
 */
public final class JavaFxVideoViewer extends StreamViewerDialog {

    private static final Logger logger = LogManager.getLogger(JavaFxVideoViewer.class);

    /** New windows take at most this fraction of the screen width. */
    private static final double INITIAL_MAX_SCREEN_FRACTION = 0.5;

    /** The size of a new window for media without video. */
    private static final int AUDIO_WIDTH = 480;
    private static final int AUDIO_HEIGHT = 270;

    private final FxPlaybackEngine engine;
    private final JavaFxPlayback playback;
    private final JFXPanel panel = new JFXPanel();

    /** The picture as it stands on screen, which a quarter turn makes as wide as it was high. */
    private final Dimension videoSize;

    JavaFxVideoViewer(final Identifier identifier, final File sourceFile, final Frame parent,
                      final ClockTimer clockTimer, final boolean modal, final FxPlaybackEngine engine,
                      final FrameIndex frames, final int quarterTurns) {
        super(identifier, parent, clockTimer, modal);
        initComponents();
        this.engine = engine;
        this.videoSize = quarterTurns % 2 == 0 ? new Dimension(engine.width(), engine.height())
                : new Dimension(engine.height(), engine.width());
        this.playback = new JavaFxPlayback(engine, frames, Platform::runLater);
        playback.setErrorHandler(error -> SwingUtilities.invokeLater(() -> showPlaybackError(error)));

        panel.setPreferredSize(initialSize());
        getContentPane().add(panel);
        Platform.runLater(() -> {
            if (playback.isDisposed()) {
                return;
            }
            panel.setScene(new Scene(picture(engine.player(), quarterTurns), Color.BLACK));
        });

        logger.info("Opened " + sourceFile.getAbsolutePath() + " (" + engine.width() + "x" + engine.height()
                + ", " + frames.frameCount() + " frames, " + String.format("%.3f", frames.framesPerSecond()) + " fps, "
                + (frames.isMeasured() ? (frames.isConstantRate() ? "constant" : "variable") + " frame rate"
                : "frame times unavailable") + ")");
        setSourceFile(sourceFile);
        clockTimer.registerListener(this);
    }

    /** Returns the video, turned clockwise and filling as much of the pane as its shape allows. */
    static StackPane picture(final MediaPlayer player, final int quarterTurns) {
        MediaView view = new MediaView(player);
        view.setPreserveRatio(true);
        view.setRotate(quarterTurns * 90.0);
        StackPane pane = new StackPane(view);
        pane.setMinSize(0, 0);
        // The view is fitted before it is turned, so on its side its width runs down the pane.
        boolean onItsSide = quarterTurns % 2 != 0;
        view.fitWidthProperty().bind(onItsSide ? pane.heightProperty() : pane.widthProperty());
        view.fitHeightProperty().bind(onItsSide ? pane.widthProperty() : pane.heightProperty());
        return pane;
    }

    private Dimension initialSize() {
        if (videoSize.width <= 0 || videoSize.height <= 0) {
            // Audio has no picture: a black window of a usual size.
            return new Dimension(AUDIO_WIDTH, AUDIO_HEIGHT);
        }
        Rectangle screen = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        double scale = Math.min(1.0, INITIAL_MAX_SCREEN_FRACTION * screen.width / videoSize.width);
        // An upright picture is limited by the screen's height.
        scale = Math.min(scale, (double) screen.height / videoSize.height);
        return new Dimension((int) (videoSize.width * scale), (int) (videoSize.height * scale));
    }

    private void showPlaybackError(final Throwable error) {
        logger.error("Playback error in " + getSourceFile(), error);
        JOptionPane.showMessageDialog(this, "Playback failed for " + getSourceFile().getName() + ":\n"
                + error.getMessage(), "Video Error", JOptionPane.ERROR_MESSAGE);
    }

    @Override
    protected void setPlayerVolume(final float volume) {
        playback.setVolume(volume);
    }

    @Override
    protected Dimension getOriginalVideoSize() {
        return new Dimension(videoSize);
    }

    /** Returns the JavaFX player's own volume and status, as {@code "1.0 PLAYING"}, for tests. */
    String playerState() throws Exception {
        return JavaFxToolkit.onFx(() -> engine.player().getVolume() + " " + engine.player().getStatus()
                + (engine.player().isMute() ? " muted" : "")).get();
    }

    @Override
    public Component getVideoComponent() {
        return panel;
    }

    @Override
    public void setCurrentTime(final long time) {
        playback.seek(time);
    }

    @Override
    protected float getPlayerFramesPerSecond() {
        return playback.framesPerSecond();
    }

    @Override
    public long getDuration() {
        return playback.durationMillis();
    }

    @Override
    public long getCurrentTime() {
        return playback.currentTimeMillis();
    }

    @Override
    public void start() {
        playback.play();
    }

    @Override
    public void pause() {
        playback.pause();
    }

    @Override
    public boolean isPlaying() {
        return playback.isPlaying();
    }

    @Override
    public void setRate(final float rate) {
        playBackRate = rate;
        playback.setRate(rate);
    }

    @Override
    public void stepForward() {
        playback.stepForward();
    }

    @Override
    public void stepBackward() {
        playback.stepBackward();
    }

    @Override
    public boolean isStepEnabled() {
        return playback.isStepEnabled();
    }

    @Override
    protected void cleanUp() {
        clockTimer.unRegisterListener(this);
        playback.dispose();
        Platform.runLater(() -> panel.setScene(null));
    }
}
