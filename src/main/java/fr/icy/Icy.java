/*
 * Copyright (c) 2010-2026. Institut Pasteur.
 *
 * This file is part of Icy.
 * Icy is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * Icy is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with Icy. If not, see <https://www.gnu.org/licenses/>.
 */

package fr.icy;

import fr.icy.common.Version;
import fr.icy.common.math.UnitUtil;
import fr.icy.common.string.StringUtil;
import fr.icy.extension.ExtensionLoader;
import fr.icy.extension.plugin.PluginDescriptor;
import fr.icy.extension.plugin.PluginInstaller;
import fr.icy.extension.plugin.PluginLauncher;
import fr.icy.extension.plugin.PluginUpdater;
import fr.icy.extension.plugin.abstract_.Plugin;
import fr.icy.gui.LookAndFeelUtil;
import fr.icy.gui.action.ActionManager;
import fr.icy.gui.dialog.ConfirmDialog;
import fr.icy.gui.dialog.IdConfirmDialog;
import fr.icy.gui.dialog.IdConfirmDialog.Confirmer;
import fr.icy.gui.frame.ExitFrame;
import fr.icy.gui.frame.IcyExternalFrame;
import fr.icy.gui.frame.NewVersionFrame;
import fr.icy.gui.frame.SplashScreenFrame;
import fr.icy.gui.frame.progress.AnnounceFrame;
import fr.icy.gui.frame.progress.ToolTipFrame;
import fr.icy.gui.main.MainFrame;
import fr.icy.gui.main.MainInterface;
import fr.icy.gui.main.MainInterfaceBatch;
import fr.icy.gui.main.MainInterfaceGui;
import fr.icy.io.FileUtil;
import fr.icy.io.Loader;
import fr.icy.model.cache.ImageCache;
import fr.icy.model.sequence.SequencePrefetcher;
import fr.icy.network.NetworkUtil;
import fr.icy.network.update.IcyUpdater;
import fr.icy.network.update.Updater;
import fr.icy.shared.logging.LogConfig;
import fr.icy.shared.logging.LogManager;
import fr.icy.system.*;
import fr.icy.system.audit.Audit;
import fr.icy.system.os.AppleUtil;
import fr.icy.system.preferences.ApplicationPreferences;
import fr.icy.system.preferences.GeneralPreferences;
import fr.icy.system.preferences.IcyPreferences;
import fr.icy.system.thread.ThreadUtil;
import org.apache.poi.hssf.usermodel.HSSFWorkbookFactory;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.usermodel.XSSFWorkbookFactory;
import org.jetbrains.annotations.Contract;
import org.jspecify.annotations.NonNull;

import javax.swing.*;
import java.awt.*;
import java.beans.PropertyVetoException;
import java.io.IOException;
import java.nio.channels.FileLock;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.logging.Logger;

import static fr.icy.shared.logging.CustomLevel.*;

/**
 * The Icy class serves as the central entry point for the application. It includes various
 * methods and fields responsible for initializing, managing, and interacting with the components
 * of the application. This class also provides functionalities for handling application restart,
 * command-line arguments, plugin interactions, and native library operations.
 *
 * @author Stéphane Dallongeville
 * @author Thomas Musset
 */
public final class Icy {
    private static final Logger LOGGER = Logger.getLogger(Icy.class.getName());

    public static final int EXIT_FORCE_DELAY = 3000;

    /**
     * Icy Version
     */
    public static final Version VERSION = new Version(3, 0, 0, Version.DevelopmentStage.ALPHA, 8, true);

    /**
     * Main interface
     */
    private static MainInterface mainInterface = null;

    /**
     * Unique instance checker
     */
    static FileLock lock = null;

    // TODO : remove this block
    /**
     * private splash for initial loading
     */
    static SplashScreenFrame splashScreen = null;

    private static boolean firstStart = false;

    /**
     * VTK library loaded flag
     */
    static boolean vtkLibraryLoaded = false;

    /**
     * No splash screen flag (default = false)
     */
    static boolean noSplash = false;
    /**
     * No exit on HeadLess mode (default = false)
     */
    static boolean noHLExit = false;
    /**
     * Exiting flag
     */
    static boolean exiting = false;

    /**
     * Startup parameters
     */
    static String[] args;
    static String[] pluginArgs;
    static String startupPluginName;
    static Plugin startupPlugin;
    static String startupImage;

    /**
     * internals
     */
    static ExitFrame exitFrame = null;
    static Thread terminer = null;

    /**
     * Flag indicating that cache module is disabled
     */
    private static boolean disableCache = false;

    /**
     * Flag indicating that network module is disabled (important to set to true by default for Icy-Updater)
     */
    private static boolean disableNetwork = false;

    /**
     * @param args Received from the command line.
     */
    public static void main(final String[] args) throws IOException {
        LogManager.init(LogConfig.builder()
                .consoleEnabled(true)
                .consoleLevel(DEBUG)
                .logFile("%h/.icy/icy_%g.log")
                .fileLevel(WARNING)
                .maxFileBytes(10 * 1024 * 1024)
                .fileCount(5)
                .build()
        );

        boolean headless = false;

        Locale.setDefault(Locale.ENGLISH);

        firstStart = UserUtil.getIcyHomeDirectory() == null;

        try {
            if (firstStart)
                UserUtil.init();
        }
        catch (final IOException e) {
            fatalError(e, true);
        }

        try {
            if (LOGGER.isLoggable(INFO))
                LOGGER.log(INFO, "Initializing…");

            // handle arguments (must be the first thing to do)
            headless = handleAppArgs(args);

            // force headless if we have a headless system
            if (!headless && GraphicsEnvironment.isHeadless())
                headless = true;

            // initialize preferences
            IcyPreferences.init();

            // check if Icy is already running
            lock = SingleInstanceCheck.lock("icy-3");
            if (lock == null) {
                // we always accept multi instance in headless mode
                if (!headless) {
                    // we need to use our custom ConfirmDialog as
                    // Icy.getMainInterface().isHeadless() will return false here
                    final Confirmer confirmer = new Confirmer(
                            "Confirmation",
                            "Icy 3 is already running on this computer. Start anyway ?",
                            JOptionPane.YES_NO_OPTION,
                            ApplicationPreferences.ID_SINGLE_INSTANCE
                    );
                    ThreadUtil.invokeNow(confirmer);

                    if (!confirmer.getResult()) {
                        if (LOGGER.isLoggable(INFO))
                            LOGGER.log(INFO, "Exiting…");
                        // save preferences
                        IcyPreferences.save();
                        // and quit
                        System.exit(0);
                        return;
                    }
                }
            }

            // fix possible IllegalArgumentException on Swing sorting
            //System.setProperty("java.util.Arrays.useLegacyMergeSort", "true");
            // set LOCI debug level (do it immediately as it can quickly show some log messages)
            if (loci.common.DebugTools.enableLogging("ERROR") && LOGGER.isLoggable(DEBUG)) {
                LOGGER.log(DEBUG, "Setting LOCI logging level to ERROR");
                //loci.common.DebugTools.setRootLevel("ERROR");
            }

            if (!headless) {
                //new Thread(() -> {
                ThreadUtil.invokeNow(() -> {
                    LookAndFeelUtil.init();

                    // TODO : remove this block
                    if (/*!headless && */!noSplash) {
                        // prepare splashScreen (ok to create it here as we are not yet in substance laf)

                        // It's important to initialize AWT now (with InvokeNow(…) for instance) to avoid
                        // the JVM deadlock bug (id: 5104239). It happen when the AWT thread is initialized
                        // while others threads load some new library with ClassLoader.loadLibrary

                        // display splash NOW (don't use ThreadUtil as headless is still false here)
                        //SwingUtilities.invokeLater(() -> {
                        // display splash screen
                        splashScreen = new SplashScreenFrame();
                        splashScreen.setVisible(true);
                        //});
                    }
                });
                //}).start();
            }

            // fast start
            // force image cache initialization so GUI won't wait after it (need preferences init)
            // TODO I don't know what is supposed to do, it just check if the cache is null, it does not init EhCache
            //new Thread(ImageCache::isInit, "Initializer: Cache").start();

            final ExtensionLoader.ExtensionLoaderListener handler = new ExtensionLoader.ExtensionLoaderListener() {
                @Override
                public void extensionLoaderChanged(final ExtensionLoader.ExtensionLoaderEvent e) {
                    ExtensionLoader.removeListener(this);

                    // build main interface
                    if (!SystemUtil.isHeadLess()) {
                        ToolTipManager.sharedInstance().setInitialDelay(10);

                        // do it on AWT thread NOW as this is what we want first
                        ThreadUtil.invokeNow(() -> {
                            try {
                                // init Look And Feel (need mainInterface instance)
                                //LookAndFeelUtil.init();

                                mainInterface = new MainInterfaceGui();
                                // init need "mainInterface" variable to be initialized
                                getMainInterface().init();
                            }
                            catch (final Throwable t) {
                                // any error here is fatal
                                fatalError(t, false);
                            }
                        });

                        // initialize OSX specific GUI stuff
                        if (SystemUtil.isMac())
                            AppleUtil.init();
                    }
                    else {
                        if (ExtensionLoader.getExtensions().isEmpty()) {
                            LOGGER.log(ERROR, "No extensions were found. Exiting…");
                            exit(false);
                        }

                        mainInterface = new MainInterfaceBatch();
                        // simple main interface init
                        getMainInterface().init();
                    }

                    // TODO : remove this block
                    // splash screen initialized --> hide it
                    if (splashScreen != null) {
                        // then do less important stuff later
                        SwingUtilities.invokeLater(() -> {
                            // we can now hide splash as we have interface
                            splashScreen.dispose();
                            splashScreen = null;
                        });
                    }

                    // initialize action manager
                    if (!SystemUtil.isHeadLess())
                        ActionManager.init();

                    // changed version ?
                    if (!ApplicationPreferences.getVersion().equals(Icy.VERSION)) {
                        // not headless ?
                        if (!SystemUtil.isHeadLess()) {
                            // display the new version information
                            final String changeLog = Icy.getChangeLog();

                            // show the new version frame
                            if (!StringUtil.isEmpty(changeLog)) {
                                ThreadUtil.invokeNow(() -> {
                                    new NewVersionFrame(Icy.getChangeLog());
                                });
                            }
                        }

                        // force check update for the new version
                        GeneralPreferences.setLastUpdateCheckTime(0);
                    }

                    if (!ExtensionLoader.isLoading() && ExtensionLoader.getExtensions().isEmpty()) {
                        LOGGER.log(ERROR, "No extensions were found. You will not be able to use Icy properly.");
                        if (!SystemUtil.isHeadLess())
                            JOptionPane.showMessageDialog(getMainInterface().getMainFrame(), new String[]{"No extensions were found.", "You will not be able to use Icy properly."}, "No extension found", JOptionPane.ERROR_MESSAGE);
                    }
                }
            };
            ExtensionLoader.addListener(handler);

            // initialize network (need preferences init)
            new Thread(NetworkUtil::init, "Initializer: Network").start();

            ThreadUtil.invokeNow(ExtensionLoader::reloadAsync);
            //SwingUtilities.invokeLater(ExtensionLoader::reloadAsync);
            //new Thread(ExtensionLoader::reloadAsync, "Initializer: Extensions").start();

            WorkbookFactory.addProvider(new HSSFWorkbookFactory());
            WorkbookFactory.addProvider(new XSSFWorkbookFactory());
        }
        catch (final Throwable t) {
            // any error at this point is fatal
            fatalError(t, headless);
        }


        // initialize exception handler
        IcyExceptionHandler.init();

        // show general information
        if (LOGGER.isLoggable(INFO)) {
            LOGGER.log(INFO, String.format("%s %s (%d bit)", SystemUtil.getJavaName(), SystemUtil.getJavaVersion(), SystemUtil.getJavaArchDataModel()));
            LOGGER.log(INFO, String.format("Running on %s %s (%s)", SystemUtil.getOSName(), SystemUtil.getOSVersion(), SystemUtil.getOSArch()));
            LOGGER.log(INFO, String.format("System total memory: %s", UnitUtil.getBytesString(SystemUtil.getTotalMemory())));
            LOGGER.log(INFO, String.format("System available memory: %s", UnitUtil.getBytesString(SystemUtil.getFreeMemory())));
            LOGGER.log(INFO, String.format("Max Java memory: %s", UnitUtil.getBytesString(SystemUtil.getJavaMaxMemory())));
            if (headless)
                LOGGER.log(INFO, "Headless mode");
        }
        if (LOGGER.isLoggable(DEBUG))
            LOGGER.log(DEBUG, String.format("Multi-Release JDK version: %d", MRJUtil.getBaseJDKVersion()));



        // prepare native library files (need preferences init)
        //new Thread(Icy::nativeLibrariesInit, "Initializer: VTK").start();
        nativeLibrariesInit();

        // image cache disabled from command line ?
        if (isCacheDisabled()) {
            if (LOGGER.isLoggable(INFO)) {
                LOGGER.log(INFO, "Image cache is disabled.");
            }
        }
        // virtual mode enabled ? --> initialize image cache
        else if (GeneralPreferences.getVirtualMode()) {
            LOGGER.log(DEBUG, "Trying to enable virtual mode at startup.");
            ImageCache.init(ApplicationPreferences.getCacheMemoryMB(), ApplicationPreferences.getCachePath());
        }

        final long currentTime = System.currentTimeMillis();
        final long halfDayInterval = 1000 * 60 * 60 * 12;

        // check only once per 12 hours slice
        if (!isNetworkDisabled() && (currentTime > (GeneralPreferences.getLastUpdateCheckTime() + halfDayInterval))) {
            // check for core update
            // TODO : enable this
            /*if (GeneralPreferences.getAutomaticUpdate())
                IcyUpdater.checkUpdate(true);*/
            // check for plugin update
            /*if (PluginPreferences.getAutomaticUpdate())
                PluginUpdater.checkUpdate(true);*/

            // update last update check time
            GeneralPreferences.setLastUpdateCheckTime(currentTime);
        }

        // update version info
        ApplicationPreferences.setVersion(Icy.VERSION);
        // set LOCI debug level
        //loci.common.DebugTools.enableLogging("ERROR");
        // set OGL debug level
        SystemUtil.setProperty("jogl.verbose", "FALSE");
        SystemUtil.setProperty("jogl.debug", "FALSE");

        if (LOGGER.isLoggable(INFO))
            LOGGER.log(INFO, String.format("Icy v%s started", VERSION.toShortString()));

        checkParameters();

        // handle startup arguments
        if (startupImage != null && !startupImage.isBlank())
            Icy.getMainInterface().addSequence(Loader.loadSequence(FileUtil.getGenericPath(startupImage), 0, false));

        // wait while updates are occurring before starting command line plugin…
        while (PluginUpdater.isCheckingForUpdate() || PluginInstaller.isProcessing())
            ThreadUtil.sleep(1);

        if (startupPluginName != null) {
            ExtensionLoader.waitWhileLoading();

            final PluginDescriptor plugin = ExtensionLoader.getPlugin(startupPluginName);

            if (plugin == null) {
                LOGGER.log(ERROR, String.format("Could not launch plugin '%s': the plugin was not found.", startupPluginName));
                LOGGER.log(ERROR, "Be sure you correctly wrote the complete class name and respected the case.");
                LOGGER.log(ERROR, "Ex: plugins.mydevid.analysis.MyPluginClass");
            }
            else
                startupPlugin = PluginLauncher.start(plugin);
        }

        // headless mode ? we can exit now…
        if (headless && !noHLExit)
            exit(false);
    }

    private static boolean handleAppArgs(final String @NonNull [] args) {
        final List<String> pluginArgsList = new ArrayList<>();

        if (LOGGER.isLoggable(DEBUG))
            LOGGER.log(DEBUG, "Handling application arguments: " + Arrays.toString(args));

        startupImage = null;
        startupPluginName = null;
        startupPlugin = null;
        boolean execute = false;
        boolean headless = false;
        disableCache = false;
        disableNetwork = false;

        // save the base arguments
        Icy.args = args;

        for (final String arg : args) {
            // store plugin arguments
            if (startupPluginName != null)
                pluginArgsList.add(arg);
            else if (execute)
                startupPluginName = arg;
                // headless mode
            else if (arg.equalsIgnoreCase("--headless") || arg.equalsIgnoreCase("-hl"))
                headless = true;
            else if (arg.equalsIgnoreCase("--nocache") || arg.equalsIgnoreCase("-nc"))
                disableCache = true;
            else if (arg.equalsIgnoreCase("--nonetwork") || arg.equalsIgnoreCase("-nnt"))
                disableNetwork = true;
                // disable splash-screen
            else if (arg.equalsIgnoreCase("--nosplash") || arg.equalsIgnoreCase("-ns"))
                noSplash = true;
                // disable default exit operation in headless mode
            else if (arg.equalsIgnoreCase("--noHLexit") || arg.equalsIgnoreCase("-nhle"))
                noHLExit = true;
                // execute plugin
            else if (arg.equalsIgnoreCase("--execute") || arg.equalsIgnoreCase("-x"))
                execute = true;
            else if (arg.trim().equalsIgnoreCase(Updater.ARG_UPDATE) || arg.trim().equalsIgnoreCase(Updater.ARG_NOSTART))
                if (LOGGER.isLoggable(WARNING))
                    LOGGER.log(WARNING, "Wrong parameter: " + arg);
                // assume image name ?
            else if (!arg.trim().isBlank())
                startupImage = arg;
        }

        // save the plugin arguments
        Icy.pluginArgs = pluginArgsList.toArray(new String[0]);

        return headless;
    }

    static void checkParameters() {
        // detect bad memory setting
        if ((ApplicationPreferences.getMaxMemoryMB() <= 128) && (ApplicationPreferences.getMaxMemoryMBLimit() > 256)) {
            final String text = "Your maximum memory setting is low, you should increase it in Preferences.";

            if (LOGGER.isLoggable(WARNING))
                LOGGER.log(WARNING, text);

            if (!Icy.getMainInterface().isHeadLess())
                new ToolTipFrame("<html>" + text + "</html>", 15, "lowMemoryTip");
        }
        else if (ApplicationPreferences.getMaxMemoryMB() < (ApplicationPreferences.getDefaultMemoryMB() / 2)) {
            if (!Icy.getMainInterface().isHeadLess()) {
                new ToolTipFrame(
                        "<html><b>Tip:</b> you can increase your maximum memory in preferences setting.</html>",
                        15,
                        "maxMemoryTip"
                );
            }
        }

        if (!Icy.getMainInterface().isHeadLess()) {
            /*ToolTipFrame tooltip;
            String message;

            // TODO: 28/09/2023 Add image for each OS (Windows, macOS & Linux)
            // welcome tip !
            message = String.format(
                    "<html>Access the main menu with the new menu bar<br>" + "<img width=\"400\" src=\"%s\" /></html>",
                    //Objects.requireNonNull(Icy.class.getResource("/image/help/main_menu.png"))
                    Objects.requireNonNull(Icy.class.getResource("/image/help/menubar_macOS.png"))
            );
            tooltip = new ToolTipFrame(message, 30, "menubarTip");
            tooltip.setSize(410, 150);

            // new Image Cache !
            message = String.format(
                    "<html><img src=\"%s\" /><br>"
                            + "This new button allow to enable/disable Icy <b>virtual mode</b>.<br><br>"
                            + "Virtual mode will force all new created images to be in <i>virtual mode</i> which mean their data can be stored on disk to spare memory.<br>"
                            + "Note that <i>virtual mode</i> is still experimental and <b>some plugins don't support it</b>"
                            + " (processed data can be lost) so use it carefully and only if you're running out of memory.<br>"
                            + "<i>You can change the image caching settings in Icy preferences</i></html>",
                    Objects.requireNonNull(Icy.class.getResource("/image/help/virtual_mode.jpg"))
            );
            tooltip = new ToolTipFrame(message, 30, "virtualMode");
            tooltip.setSize(380, 240);

            // new Magic Wand!
            message = String.format(
                    "<html><img src=\"%s\" /><br>" + "<b>Magic Wand</b> is now available in Icy !<br><br>"
                            + "You can access its settings from preferences :<br><img src=\"%s\" /></html>",
                    Objects.requireNonNull(Icy.class.getResource("/image/help/magic_wand.png")),
                    Objects.requireNonNull(Icy.class.getResource("/image/help/icy_prefs.png"))
            );
            tooltip = new ToolTipFrame(message, 30, "magicWand");
            tooltip.setSize(300, 260);*/
        }
    }

    /**
     * Check if Icy was just installed (no extension, no native libraries)
     */
    static void checkFirstInstall() {

    }

    static void fatalError(final Throwable t, final boolean headless) {
        // TODO remove this block
        // hide splashScreen if needed
        //if ((splashScreen != null) && (splashScreen.isVisible()))
        //splashScreen.dispose();

        // show error in console
        LOGGER.log(FATAL, "A fatal error occurred while starting Icy.", t);
        // and show error in dialog if not headless
        if (!headless) {
            JOptionPane.showMessageDialog(
                    null,
                    IcyExceptionHandler.getErrorMessage(t, true),
                    "Fatal error",
                    JOptionPane.ERROR_MESSAGE
            );
        }

        // exit with error code 1
        System.exit(1);
    }

    /**
     * Restart application with user confirmation
     */
    public static void confirmRestart() {
        confirmRestart(null);
    }

    /**
     * Restart application with user confirmation (custom message)
     */
    public static void confirmRestart(final String message) {
        final String mess;

        if (StringUtil.isEmpty(message))
            mess = "Application need to be restarted so changes can take effect. Do it now ?";
        else
            mess = message;

        if (ConfirmDialog.confirm(mess))
            // restart application now
            exit(true);
    }

    /**
     * Show announcement to restart application
     */
    public static void announceRestart() {
        announceRestart(null);
    }

    /**
     * Show announcement to restart application (custom message)
     */
    public static void announceRestart(final String message) {
        final String mess;

        if (StringUtil.isEmpty(message))
            mess = "Application need to be restarted so changes can take effet.";
        else
            mess = message;

        if (Icy.getMainInterface().isHeadLess()) {
            // just display this message
            if (LOGGER.isLoggable(INFO))
                LOGGER.log(INFO, mess);
        }
        else {
            new AnnounceFrame(mess, "Restart Now", () -> {
                // restart application now
                exit(true);
            }, 20);
        }
    }

    /**
     * Returns <code>true</code> if application can exit.<br>
     * Shows a confirmation dialog if setting requires it or if it's unsafe to exit now.
     */
    public static boolean canExit(final boolean showConfirm) {
        // we first check if externals listeners allow exiting
        if (!getMainInterface().canExitExternal())
            return false;

        // headless mode --> allow exit
        if (Icy.getMainInterface().isHeadLess())
            return true;

        // PluginInstaller or WorkspaceInstaller not running
        final boolean safeExit = !PluginInstaller.isProcessing();

        // not safe, need confirmation
        if (!safeExit) {
            return ConfirmDialog.confirm(
                    "Quit the application",
                    "Some processes are not yet completed, are you sure you want to quit ?",
                    ConfirmDialog.YES_NO_CANCEL_OPTION
            );
        }
        else if (showConfirm && GeneralPreferences.getExitConfirm()) {
            // we need user confirmation
            return IdConfirmDialog.confirm("Quit the application ?", GeneralPreferences.ID_CONFIRM_EXIT);
        }

        return true;
    }

    /**
     * Exit Icy, returns <code>true</code> if the operation should success.<br>
     * Note that the method is asynchronous so you still have a bit of time to execute some stuff before the application
     * actually exit.
     */
    public static boolean exit(final boolean restart) {
        // check we can exit application
        if (!canExit(!restart))
            return false;

        // already existing
        if (exiting && terminer.isAlive()) {
            // set focus on exit frame
            if (exitFrame != null)
                exitFrame.requestFocus();
            // return true;
            return true;
        }

        // we don't want to be in EDT here and avoid BG runner
        // as we test for BG runner completion
        terminer = new Thread(() -> {
            // mark the application as exiting
            exiting = true;

            if (LOGGER.isLoggable(INFO))
                LOGGER.log(INFO, "Exiting…");

            // get main frame
            final MainFrame mainFrame = Icy.getMainInterface().getMainFrame();

            // disconnect from chat (not needed but preferred)
            // if (mainFrame != null)
            // mainFrame.getChat().disconnect("Icy closed");

            // close all icyFrames (force wait completion)
            ThreadUtil.invokeNow(() -> {
                // for (IcyFrame frame : IcyFrame.getAllFrames())
                // frame.close();
                // close all JInternalFrames
                final JDesktopPane desktopPane = Icy.getMainInterface().getDesktopPane();

                if (desktopPane != null) {
                    for (final JInternalFrame frame : desktopPane.getAllFrames()) {
                        try {
                            try {
                                frame.setClosed(true);
                            }
                            catch (final PropertyVetoException e) {
                                // if (frame.getDefaultCloseOperation() !=
                                // WindowConstants.DISPOSE_ON_CLOSE)
                                frame.dispose();
                            }
                            catch (final Throwable t) {
                                // error on close ? --> try dispose
                                frame.dispose();
                            }
                        }
                        catch (final Throwable t) {
                            // ignore further error here…
                        }
                    }
                }

                // then close all external frames except main frame
                for (final JFrame frame : Icy.getMainInterface().getExternalFrames()) {
                    if (frame != mainFrame) {
                        if (frame instanceof final IcyExternalFrame iFrame) {
                            iFrame.close();
                            if (iFrame.getDefaultCloseOperation() != WindowConstants.DISPOSE_ON_CLOSE)
                                iFrame.dispose();
                        }
                        else
                            frame.dispose();
                    }
                }
            });

            // stop daemon plugin
            ExtensionLoader.stopDaemons();
            // shutdown background processor after frame close
            ThreadUtil.shutdown();
            // shutdown prefetcher
            SequencePrefetcher.shutdown();

            // headless mode
            if (Icy.getMainInterface().isHeadLess()) {
                // final long start = System.currentTimeMillis();
                // // wait 10s max for background processors completed theirs tasks
                // while (!ThreadUtil.isShutdownAndTerminated() && ((System.currentTimeMillis()
                // - start) < 10 * 1000))
                // ThreadUtil.sleep(1);

                // wait that background processors completed theirs tasks
                while (!ThreadUtil.isShutdownAndTerminated())
                    ThreadUtil.sleep(1);
            }
            else {
                // need to create the exit frame in EDT
                ThreadUtil.invokeNow(() -> {
                    // create and display the exit frame
                    exitFrame = new ExitFrame(EXIT_FORCE_DELAY);
                });

                // wait that background processors completed theirs tasks
                while (!ThreadUtil.isShutdownAndTerminated() && !exitFrame.isForced())
                    ThreadUtil.sleep(1);

                // need to dispose the exit frame in EDT (else we can have deadlock)
                ThreadUtil.invokeNow(() -> {
                    // can close the exit frame now
                    exitFrame.dispose();
                });
            }

            // need to dispose the main frame in EDT (else we can have deadlock)
            ThreadUtil.invokeNow(() -> {
                // finally close the main frame
                if (mainFrame != null)
                    mainFrame.dispose();
            });

            // save preferences
            IcyPreferences.save();
            // save audit data
            Audit.save();
            // cache cleanup
            ImageCache.shutDown();

            // clean up native library files
            // unPrepareNativeLibraries();

            // release lock
            if (lock != null)
                SingleInstanceCheck.release(lock);

            final boolean doUpdate = IcyUpdater.getWantUpdate();

            // launch updater if needed
            if (doUpdate || restart)
                IcyUpdater.launchUpdater(doUpdate, restart);

            if (LOGGER.isLoggable(INFO))
                LOGGER.log(INFO, "Done.");

            // good exit
            System.exit(0);
        });

        terminer.setName("Icy Shutdown");
        terminer.start();

        return true;
    }

    /**
     * Return true is VTK library loaded.
     */
    @Contract(pure = true)
    public static boolean isVtkLibraryLoaded() {
        return vtkLibraryLoaded;
    }

    /**
     * @return {@code true} if the cache module is disabled (not loaded).
     */
    @Contract(pure = true)
    public static boolean isCacheDisabled() {
        return disableCache;
    }

    /**
     * @return {@code true} if the network module is disabled (not loaded).
     */
    @Contract(pure = true)
    public static boolean isNetworkDisabled() {
        return disableNetwork;
    }

    /**
     * Return true is the application is currently exiting.
     */
    @Contract(pure = true)
    public static boolean isExiting() {
        return exiting;
    }

    /**
     * Return the main Icy interface.
     */
    public static MainInterface getMainInterface() {
        // batch mode
        if (mainInterface == null)
            mainInterface = new MainInterfaceBatch();

        return mainInterface;
    }

    /**
     * Returns the command line arguments
     */
    @Contract(pure = true)
    public static String[] getCommandLineArgs() {
        return args;
    }

    /**
     * Returns the plugin command line arguments
     */
    @Contract(pure = true)
    public static String[] getCommandLinePluginArgs() {
        return pluginArgs;
    }

    /**
     * Clear the plugin command line arguments.<br>
     * This method should be called after the launching plugin actually 'consumed' the startup
     * arguments.
     */
    public static void clearCommandLinePluginArgs() {
        pluginArgs = new String[0];
    }

    /**
     * Returns the startup plugin if any
     */
    @Contract(pure = true)
    public static Plugin getStartupPlugin() {
        return startupPlugin;
    }

    /**
     * Return content of the <code>CHANGELOG</code> file
     */
    public static @NonNull String getChangeLog() {
        if (FileUtil.exists("CHANGELOG.md"))
            return new String(FileUtil.load("CHANGELOG.md", false));

        return "";
    }

    /**
     * Return content of the <code>LICENSE</code> file
     */
    public static @NonNull String getLicense() {
        if (FileUtil.exists("LICENSE"))
            return new String(FileUtil.load("LICENSE", false));

        return "";
    }

    /**
     * Return content of the <code>README</code> file
     */
    public static @NonNull String getReadMe() {
        if (FileUtil.exists("README.md"))
            return new String(FileUtil.load("README.md", false));

        return "";
    }

    static void nativeLibrariesInit() {
        // VTK for 3D rendering
        loadVTK();

        // disable native lib support for JAI as we don't provide them
        SystemUtil.setProperty("com.sun.media.jai.disableMediaLib", "true");
    }

    private static void loadVTK() {
        if (LOGGER.isLoggable(INFO))
            LOGGER.log(INFO, "Loading VTK…");

        //try {
        fr.icy.shared.vtk.Loader.init();
        //vtkLibraryLoaded = true;
        //LOGGER.log(INFO, "VTK library loaded.");
        //}
        //catch (final Throwable t) {
        //vtkLibraryLoaded = false;
        //LOGGER.log(ERROR, "Could not initialize VTK.", t);
        //}
    }
}
