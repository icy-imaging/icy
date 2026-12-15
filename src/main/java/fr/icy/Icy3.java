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

import fr.icy.gui.dialog.IdConfirmDialog;
import fr.icy.shared.logging.LogConfig;
import fr.icy.shared.logging.LogManager;
import fr.icy.system.SingleInstanceCheck;
import fr.icy.system.preferences.ApplicationPreferences;

import javax.swing.*;
import java.awt.*;
import java.io.IOException;
import java.nio.channels.FileLock;
import java.util.logging.Logger;

import static fr.icy.shared.logging.CustomLevel.*;

/**
 * WIP, do not use.
 */
public final class Icy3 {
    private static final Logger LOGGER = Logger.getLogger(Icy3.class.getName());

    private static FileLock lock = null;
    private static volatile boolean headless = true;

    private static void main(final String[] args) {
        try {
            LogManager.init(LogConfig.builder()
                    .consoleEnabled(true)
                    .consoleLevel(DEBUG)
                    .logFile("%h/.icy/icy_%g.log")
                    .fileLevel(WARNING)
                    .maxFileBytes(10 * 1024 * 1024)
                    .fileCount(5)
                    .build()
            );
        }
        catch (final IOException e) {
            LOGGER.log(FATAL, "Failed to create log file.", e);
            exit(1);
            return;
        }

        if (LOGGER.isLoggable(INFO))
            LOGGER.log(INFO, "Starting Icy…");

        handleArgs(args);

        lock = SingleInstanceCheck.lock("icy-3");
        if (lock == null && !headless) {
            final IdConfirmDialog.Confirmer confirmer = new IdConfirmDialog.Confirmer(
                    "Confirmation",
                    "Icy 3 is already running on this computer. Start anyway ?",
                    JOptionPane.YES_NO_OPTION,
                    ApplicationPreferences.ID_SINGLE_INSTANCE
            );
            SwingUtilities.invokeLater(confirmer);

            if (!confirmer.getResult()) {
                // save preferences
                //IcyPreferences.save();
                // and quit
                exit(0);
                return;
            }
        }

        init();

        if (headless)
            initHeadless();
        else
            initGUI();
    }

    private static void exit(final int code) {
        if (LOGGER.isLoggable(INFO))
            LOGGER.log(INFO, "Exiting…");
        if (lock != null)
            SingleInstanceCheck.release(lock);

        System.exit(code);
    }

    private static void handleArgs(final String[] args) {
        boolean headless = false;

        if (args != null) {
            for (final String arg : args) {
                if (arg.equals("--headless") || arg.equals("-h"))
                    headless = true;
                else {
                    if (LOGGER.isLoggable(WARNING))
                        LOGGER.log(WARNING, "Unknown argument: " + arg);
                    printUsage();
                    exit(1);
                    return;
                }
            }
        }

        Icy3.headless = headless | GraphicsEnvironment.isHeadless();
    }

    private static void printUsage() {
        if (LOGGER.isLoggable(INFO)) {
            LOGGER.log(INFO, "Icy command line options:");
            LOGGER.log(INFO, "  --headless, -h  Disable graphical mode");
        }
    }

    private static void init() {
        // TODO: init preferences
        // TODO: load extensions
    }

    private static void initGUI() {
        // TODO: load VTK
    }

    private static void initHeadless() {
        // TODO: handle images and auto plugin
    }
}
