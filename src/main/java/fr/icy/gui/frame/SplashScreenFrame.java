/*
 * Copyright (c) 2010-2024. Institut Pasteur.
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

package fr.icy.gui.frame;

import fr.icy.Icy;
import fr.icy.common.math.Random;
import fr.icy.common.reflect.ClassUtil;
import fr.icy.gui.LookAndFeelUtil;
import fr.icy.io.FileUtil;
import fr.icy.io.ResourceUtil;
import fr.icy.model.image.ImageUtil;
import fr.icy.shared.logging.CustomLevel;
import fr.icy.system.SystemUtil;

import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.jar.JarInputStream;
import java.util.logging.Logger;

/**
 * Animated ICY Logo.
 *
 * @author Fabrice de Chaumont
 * @author Stéphane Dallongeville
 * @author Thomas Musset
 */
public class SplashScreenFrame extends JFrame {
    private static final Logger LOGGER = Logger.getLogger(SplashScreenFrame.class.getName());

    public static class SplashPanel extends JPanel {
        private static final String SPLASH_FOLDER = ResourceUtil.IMAGE_PATH + "splash";
        private static final int DEFAULT_WIDTH = 800; //960;
        private static final int DEFAULT_HEIGHT = 200; //300;

        private BufferedImage image;

        public SplashPanel() {
            super(new BorderLayout());
            image = null;

            final boolean dark = LookAndFeelUtil.isDarkMode();
            final String resFolder = SPLASH_FOLDER + (dark ? "/dark" : "/light");

            // FIXME: This code does not work when executing from JAR, but works from IDE
            /*final URL resURL = Icy.class.getResource(resFolder);
            if (resURL != null) {
                String[] files = FileUtil.getFiles(resURL.getFile(), null, false, false, false);

                final int size = files.length;

                if (LOGGER.isLoggable(CustomLevel.DEBUG))
                    LOGGER.log(CustomLevel.DEBUG, "Loading splashscreen image from " + resFolder + ". Found " + size + " files.");

                if (size > 0)
                    image = ImageUtil.load(files[Random.nextInt(size)]);
                else {
                    try {
                        files = ClassUtil.getResourcesInPackage(resFolder, null, true, false, false, false).toArray(new String[0]);
                        if (files.length > 0) {
                            final URL url = getClass().getResource("/" + files[Random.nextInt(files.length)]);
                            if (url != null)
                                image = ImageUtil.load(url, true);
                        }
                        else {
                            LOGGER.log(CustomLevel.INFO, "Trying to load without random…");
                            final URL resFile = Icy.class.getResource(resFolder + "/0.png");
                            if (resFile != null)
                                image = ImageUtil.load(resFile);
                            else LOGGER.log(CustomLevel.WARNING, "Cannot load splashscreen image from " + resFolder);
                        }
                    }
                    catch (final Exception e) {
                        if (LOGGER.isLoggable(CustomLevel.WARNING))
                            LOGGER.log(CustomLevel.WARNING, "Cannot load splashscreen image.", e);
                    }
                }
            }
            else {
                LOGGER.log(CustomLevel.WARNING, "Cannot open resource folder " + resFolder);
            }*/

            final URL resFile = Icy.class.getResource(resFolder + "/" + Random.nextInt(2) + ".png");
            if (resFile != null)
                image = ImageUtil.load(resFile);
            else LOGGER.log(CustomLevel.WARNING, "Cannot load splashscreen image from " + resFolder);

            if (image != null)
                setPreferredSize(new Dimension(image.getWidth(), image.getHeight() + 15));
            else
                setPreferredSize(new Dimension(DEFAULT_WIDTH, DEFAULT_HEIGHT + 15));

            final JProgressBar pb = new JProgressBar(0, 100);
            pb.setPreferredSize(new Dimension(DEFAULT_WIDTH, 15));
            pb.setIndeterminate(true);
            pb.setString("Loading extensions, please wait…");
            pb.setStringPainted(true);
            add(pb, BorderLayout.SOUTH);
        }

        @Override
        public void paint(final Graphics g) {
            super.paint(g);

            if (image != null)
                g.drawImage(image, 0, 0, this);
        }
    }

    public SplashScreenFrame() {
        super("Icy");

        setAlwaysOnTop(true);

        final SplashPanel splash = new SplashPanel();

        setUndecorated(true);

        add(splash);
        pack();

        setLocationRelativeTo(null);

    }
}
