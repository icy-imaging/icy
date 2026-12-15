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

package fr.icy.common.reflect;

import fr.icy.common.string.StringUtil;
import fr.icy.extension.ExtensionLoader;
import fr.icy.io.FileUtil;
import fr.icy.io.jar.JarUtil;
import fr.icy.system.SystemUtil;
import org.jetbrains.annotations.Contract;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Modifier;
import java.net.JarURLConnection;
import java.net.URL;
import java.net.URLConnection;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.logging.Logger;
import java.util.zip.ZipFile;

import static fr.icy.shared.logging.CustomLevel.*;

/**
 * @author Stéphane Dallongeville
 * @author Thomas Musset
 */
public class ClassUtil {
    private static final Logger LOGGER = Logger.getLogger(ClassUtil.class.getName());

    /**
     * Return the current thread context class loader
     */
    public static ClassLoader getContextClassLoader() {
        return SystemUtil.getContextClassLoader();
    }

    /**
     * Return the system class loader
     */
    public static ClassLoader getSystemClassLoader() {
        return SystemUtil.getSystemClassLoader();
    }

    /**
     * @return The Java primitive type represented by the given name, or null if the given name does
     * not represent a primitive type
     */
    @Contract(pure = true)
    public static @Nullable Class<?> getPrimitiveType(final @NonNull String primitiveName) {
        return switch (primitiveName) {
            case "byte" -> byte.class;
            case "short" -> short.class;
            case "int" -> int.class;
            case "long" -> long.class;
            case "char" -> char.class;
            case "float" -> float.class;
            case "double" -> double.class;
            case "boolean" -> boolean.class;
            case "void" -> void.class;
            default -> null;
        };
    }

    /**
     * Get a Class object of a specified class name.<br>
     * First search in Plugin Class loader then from the system class loader.<br>
     * Primitive types are accepted.
     */
    public static Class<?> findClass(final String className) throws ClassNotFoundException {
        try {
            // first try to load from Plugin class loader
            return ExtensionLoader.loadClass(className);
        }
        catch (final ClassNotFoundException e1) {
            try {
                // then try to load from System class loader
                return ClassLoader.getSystemClassLoader().loadClass(className);
            }
            catch (final ClassNotFoundException e2) {
                // try forName style from Plugin class loader with initialization
                Class<?> c = null;
                final ClassLoader cl = ExtensionLoader.getLoader();
                try {
                    c = Class.forName(className, true, cl);
                }
                catch (final ClassNotFoundException e3) {
                    // ignore
                }

                if (c != null)
                    return c;

                // try forName style from Plugin class loader without initialization
                try {
                    c = Class.forName(className, false, cl);
                }
                catch (final ClassNotFoundException e4) {
                    // ignore
                }

                if (c != null)
                    return c;

                // try with primitive type…
                final Class<?> result = getPrimitiveType(className);

                if (result != null)
                    return result;

                // last luck…
                return Class.forName(className);
            }
        }
    }

    /**
     * Transform the specified path in a qualified name.<br>
     * <br>
     * ex: "document/class/loader.class" --&gt; "document.class.loader.class" (unix)
     * "document\class\loader.class" --&gt; "document.class.loader.class" (win)
     */
    public static @NonNull String getQualifiedNameFromPath(final String path) {
        return FileUtil.getGenericPath(path).replace(FileUtil.separatorChar, '.');
    }

    /**
     * Transform the specified qualified name in a path.<br>
     * Be careful, this function does not handle the file extension.<br>
     * <br>
     * ex : "plugins.user.loader.test" --&gt; "plugins/user/loader/test"
     */
    @Contract(pure = true)
    public static @NonNull String getPathFromQualifiedName(final @NonNull String qualifiedName) {
        return qualifiedName.replace('.', FileUtil.separatorChar);
    }

    /**
     * Get package name<br>
     * ex : "plugin.test.myClass" --&gt; "plugin.test"
     */
    public static @NonNull String getPackageName(final @NonNull String className) {
        final int index = className.lastIndexOf('.');

        if (index != -1)
            return className.substring(0, index);

        return "";
    }

    /**
     * Get first package name<br>
     * ex : "plugin.test.myClass" --&gt; "plugin"
     */
    public static @NonNull String getFirstPackageName(final String className) {
        final String packageName = getPackageName(className);
        final int index = packageName.lastIndexOf('.');

        if (index != -1)
            return packageName.substring(0, index);

        return packageName;
    }

    /**
     * Get the base class name<br>
     * ex : "plugin.myClass$InternClass$1" --&gt; "plugin.myClass"
     */
    public static @NonNull String getBaseClassName(final @NonNull String className) {
        // handle inner classes…
        final int lastDollar = className.indexOf('$');
        if (lastDollar > 0)
            return className.substring(0, lastDollar);

        return className;
    }

    /**
     * Get a simple class name<br>
     * ex : "plugin.test.myClass$InternClass$1" --&gt; "myClass$InternClass$1"
     */
    public static @NonNull String getSimpleClassName(final @NonNull String className) {
        final int index = className.lastIndexOf('.');

        if (index != -1)
            return className.substring(index + 1);

        return className;
    }

    /**
     * Returns the source JAR file (if any) from where the specified class has been loaded from
     */
    public static @NonNull String getJarPath(final @NonNull Class<?> c) {
        final URL url = c.getResource('/' + c.getName().replace('.', '/') + ".class");

        // JAR url ?
        if ((url != null) && url.getProtocol().equalsIgnoreCase("jar")) {
            String result;
            int ind;

            // extract
            result = url.getPath();

            ind = result.indexOf(':');
            if (ind != -1)
                result = result.substring(ind + 1);

            ind = result.indexOf('!');
            if (ind != -1)
                result = result.substring(0, ind);

            return new File(result).getAbsolutePath();
        }

        return "";
    }

    /**
     * Return true if clazz implements the specified interface
     */
    @Contract(value = "null -> new", pure = true)
    public static Class<?> @NonNull [] getInterfaces(final Class<?> c) {
        if (c == null)
            return new Class[0];

        return c.getInterfaces();
    }

    /**
     * Return true if the class is abstract
     */
    @Contract("null -> false")
    public static boolean isAbstract(final Class<?> c) {
        if (c == null)
            return false;

        return Modifier.isAbstract(c.getModifiers());
    }

    /**
     * Return true if the class is public
     */
    @Contract("null -> false")
    public static boolean isPublic(final Class<?> c) {
        if (c == null)
            return false;

        return Modifier.isPublic(c.getModifiers());
    }

    /**
     * Return true if the class is private
     */
    @Contract("null -> false")
    public static boolean isPrivate(final Class<?> c) {
        if (c == null)
            return false;

        return Modifier.isPrivate(c.getModifiers());
    }

    /**
     * Return true if clazz is the same class or extends baseClass
     */
    @Contract(value = "null, _ -> false; !null, null -> false", pure = true)
    public static boolean isSubClass(final Class<?> clazz, final Class<?> baseClass) {
        if ((clazz == null) || (baseClass == null))
            return false;

        return baseClass.isAssignableFrom(clazz);
    }

    /**
     * This method returns all resources that are located in the package identified by the given
     * <code>packageName</code>.<br>
     * <b>WARNING:</b><br>
     * This is a relatively expensive operation. Depending on your classpath multiple directories, JAR and WAR files may
     * need to be scanned.<br>
     * Original code written by Jorg Hohwiller for the m-m-m project (<a href="http://m-m-m.sf.net">http://m-m-m.sf.net</a>)
     *
     * @param packageName   is the name of the {@link Package} to scan (ex: "java.awt.metrics")
     * @param extension     resource extension if we want to retrieve only a specific type of resource (ex: ".class")<br>
     *                      Note that extension filtering is not case-sensitive.
     * @param recursive     if set to <code>true</code> files from sub packages/folder are also returned.
     * @param includeFolder if <code>true</code> folder entries are also returned
     * @param includeJar    if <code>true</code> all sub JAR files are also scanned
     * @param includeHidden if <code>true</code> all hidden files (starting by '.' character) are also scanned
     * @return all files contained in this package represented in path format (ex: "java/awt/geom/Rectangle2D.class")
     */
    public static @NonNull List<String> getResourcesInPackage(final String packageName, final String extension, final boolean recursive, final boolean includeFolder, final boolean includeJar, final boolean includeHidden) throws IOException {
        final List<String> result = new ArrayList<>();

        getResourcesInPackage(packageName, extension, recursive, includeFolder, includeJar, includeHidden, result);

        return result;
    }

    /**
     * Internal use.
     */
    private static void getResourcesInPackage(final String packageName, final String extension, final boolean recursive, final boolean includeFolder, final boolean includeJar, final boolean includeHidden, final List<String> result) throws IOException {
        final ClassLoader classLoader = Thread.currentThread().getContextClassLoader();
        final String path = ClassUtil.getPathFromQualifiedName(packageName);
        final Enumeration<URL> urls = classLoader.getResources(path);
        final String ext = StringUtil.isEmpty(extension) ? "" : extension.toLowerCase();

        while (urls.hasMoreElements()) {
            final URL packageUrl = urls.nextElement();
            final String urlPath = URLDecoder.decode(packageUrl.getFile(), StandardCharsets.UTF_8);
            final String protocol = packageUrl.getProtocol().toLowerCase();

            if ("file".equals(protocol))
                getResourcesInPath(urlPath, packageName, recursive, includeFolder, includeJar, includeHidden, result);
            else if ("jar".equals(protocol)) {
                final JarURLConnection connection = (JarURLConnection) packageUrl.openConnection();
                final JarFile jarFile = connection.getJarFile();
                final Enumeration<JarEntry> jarEntryEnumeration = jarFile.entries();
                final String pathWithPrefix = path + '/';
                final int prefixLength = path.length() + 1;

                while (jarEntryEnumeration.hasMoreElements()) {
                    final JarEntry jarEntry = jarEntryEnumeration.nextElement();
                    String absoluteFileName = jarEntry.getName();

                    if (StringUtil.isEmpty(extension) || absoluteFileName.endsWith(ext)) {
                        if (absoluteFileName.startsWith("/"))
                            absoluteFileName = absoluteFileName.substring(1);

                        boolean accept = true;
                        if (absoluteFileName.startsWith(pathWithPrefix)) {
                            if (!recursive) {
                                final int index = absoluteFileName.indexOf('/', prefixLength);
                                if (index != -1)
                                    accept = false;
                            }

                            if (!includeFolder && jarEntry.isDirectory())
                                accept = false;

                            if (accept)
                                result.add(absoluteFileName);
                        }
                    }
                }

                jarFile.close();
            }
        }
    }

    /**
     * This method returns all resources that are located in the specified path.<br>
     *
     * @param path          path to scan.
     * @param recursive     if <code>true</code> all subfolder are also scanned.
     * @param includeJar    if <code>true</code> all JAR files are also scanned
     * @param includeHidden if <code>true</code> all hidden files (starting by '.' character) are also scanned
     * @return list of found resources.
     */
    public static @NonNull List<String> getResourcesInPath(final String path, final boolean recursive, final boolean includeFolder, final boolean includeJar, final boolean includeHidden) {
        final List<String> result = new ArrayList<>();

        getResourcesInPath(path, ClassUtil.getQualifiedNameFromPath(path), recursive, includeFolder, includeJar, includeHidden, result);

        return result;
    }

    /**
     * This method returns all resources that are located in the specified path.<br>
     *
     * @param path          path to scan.
     * @param basePath      path prefix
     * @param recursive     if <code>true</code> all subfolder are also scanned.
     * @param includeJar    if <code>true</code> all JAR files are also scanned
     * @param includeHidden if <code>true</code> all hidden files (starting by '.' character) are also scanned
     * @return list of found class.
     */
    public static @NonNull List<String> getResourcesInPath(final String path, final String basePath, final boolean recursive, final boolean includeFolder, final boolean includeJar, final boolean includeHidden) {
        final List<String> result = new ArrayList<>();

        getResourcesInPath(path, basePath, recursive, includeFolder, includeJar, includeHidden, result);

        return result;
    }

    /**
     * This method returns all resources that are located in the specified path.<br>
     *
     * @param path          path to scan.
     * @param basePath      path prefix
     * @param recursive     if <code>true</code> all subfolder are also scanned.
     * @param includeJar    if <code>true</code> all JAR files are also scanned
     * @param includeHidden if <code>true</code> all hidden files (starting by '.' character) are also scanned
     * @param result        result list
     */
    public static void getResourcesInPath(final String path, final String basePath, final boolean recursive, final boolean includeFolder, final boolean includeJar, final boolean includeHidden, final List<String> result) {
        final File file = new File(path);
        final String qualifiedPath;

        if (StringUtil.isEmpty(basePath))
            qualifiedPath = "";
        else
            qualifiedPath = basePath + "/";

        if (file.isDirectory()) {
            if (recursive)
                findResourcesRecursive(file, includeFolder, includeJar, includeHidden, result, qualifiedPath);
            else {
                for (final File subFile : Objects.requireNonNull(file.listFiles()))
                    findResourceInFile(subFile, includeJar, includeHidden, result, qualifiedPath);
            }
        }
        else
            findResourceInFile(file, includeJar, includeHidden, result, qualifiedPath);
    }

    private static void findResourcesRecursive(final @NonNull File directory, final boolean includeFolder, final boolean includeJar, final boolean includeHidden, final List<String> result, final String basePath) {
        for (final File childFile : Objects.requireNonNull(directory.listFiles())) {
            final String childFilename = childFile.getName();

            // folder ?
            if (childFile.isDirectory()) {
                if (!includeHidden && childFilename.startsWith("."))
                    continue;

                // include this folder entry
                if (includeFolder)
                    result.add(basePath + childFilename);

                // then search in subfolder
                findResourcesRecursive(childFile, includeJar, includeFolder, includeHidden, result,
                        basePath + childFilename + '/');
            }
            else
                findResourceInFile(childFile, includeJar, includeHidden, result, basePath);
        }
    }

    /**
     * Search for all classes in the specified file
     */
    public static void findResourceInFile(final @NonNull File file, final boolean includeJar, final boolean includeHidden, final List<String> result, final String basePath) {
        final String shortName = file.getName();

        if (!includeHidden && shortName.startsWith("."))
            return;

        final String fileName = file.getPath();

        if (FileUtil.getFileExtension(fileName, false).equalsIgnoreCase("jar")) {
            if (includeJar)
                JarUtil.getAllFiles(fileName, false, includeHidden, result);
        }
        else
            result.add(basePath + shortName);
    }

    /**
     * This method finds all classes that are located in the package identified by the given
     * <code>packageName</code>.<br>
     * <b>ATTENTION:</b><br>
     * This is a relatively expensive operation. Depending on your classpath multiple
     * directories, JAR-, and WAR-files may need to be scanned. <br>
     *
     * @param packageName        is the name of the {@link Package} to scan.
     * @param includeSubPackages - if <code>true</code> all sub-packages of the specified {@link Package} will be
     *                           included in the search.
     * @return found classes set
     * @throws IOException if the operation failed with an I/O error.
     */
    public static @NonNull Set<String> findClassNamesInPackage(final String packageName, final boolean includeSubPackages) throws IOException {
        final HashSet<String> classes = new HashSet<>();

        findClassNamesInPackage(packageName, includeSubPackages, classes);

        return classes;
    }

    /**
     * This method finds all classes that are located in the package identified by the given
     * <code>packageName</code>.<br>
     * <b>ATTENTION:</b><br>
     * This is a relatively expensive operation. Depending on your classpath multiple
     * directories, JAR-, and WAR-files may need to be scanned. <br>
     * Original code written by Jorg Hohwiller for the m-m-m project (<a href="https://m-m-m.sourceforge.net">https://m-m-m.sourceforge.net</a>)
     *
     * @param packageName        is the name of the {@link Package} to scan.
     * @param includeSubPackages - if <code>true</code> all sub-packages of the specified {@link Package} will be
     *                           included in the search.
     * @param classes            save found classes here
     */
    public static void findClassNamesInPackage(final String packageName, final boolean includeSubPackages, final Set<String> classes) throws IOException {
        final ClassLoader classLoader = Thread.currentThread().getContextClassLoader();
        final String path = ClassUtil.getPathFromQualifiedName(packageName);
        final Enumeration<URL> urls = classLoader.getResources(path);

        while (urls.hasMoreElements()) {
            final URL packageUrl = urls.nextElement();
            final String urlPath = URLDecoder.decode(packageUrl.getFile(), StandardCharsets.UTF_8);
            final String protocol = packageUrl.getProtocol().toLowerCase();

            if ("file".equals(protocol))
                findClassNamesInPath(urlPath, packageName, includeSubPackages, classes);
            else if ("jar".equals(protocol)) {
                final JarURLConnection connection = (JarURLConnection) packageUrl.openConnection();
                final JarFile jarFile = connection.getJarFile();
                final Enumeration<JarEntry> jarEntryEnumeration = jarFile.entries();
                final String pathWithPrefix = path + '/';
                final int prefixLength = path.length() + 1;

                while (jarEntryEnumeration.hasMoreElements()) {
                    final JarEntry jarEntry = jarEntryEnumeration.nextElement();
                    String absoluteFileName = jarEntry.getName();

                    if (absoluteFileName.endsWith(".class")) {
                        if (absoluteFileName.startsWith("/"))
                            absoluteFileName = absoluteFileName.substring(1);

                        boolean accept = true;
                        if (absoluteFileName.startsWith(pathWithPrefix)) {
                            final String qualifiedName = absoluteFileName.replace('/', '.');

                            if (!includeSubPackages) {
                                final int index = absoluteFileName.indexOf('/', prefixLength);
                                if (index != -1)
                                    accept = false;
                            }

                            if (accept) {
                                final String className = filenameToClassname(qualifiedName);
                                if (className != null)
                                    classes.add(className);
                            }
                        }
                    }
                }

                jarFile.close();
            }
        }
    }

    /**
     * This method finds all classes that are located in the specified directory.<br>
     *
     * @param path          path to scan.
     * @param includeSubDir if <code>true</code> all subdirectory are also scanned.
     * @return set of found class.
     */
    public static @NonNull HashSet<String> findClassNamesInPath(final String path, final boolean includeSubDir) {
        return findClassNamesInPath(path, ClassUtil.getQualifiedNameFromPath(path), includeSubDir, true);
    }

    /**
     * This method finds all classes that are located in the specified directory.<br>
     *
     * @param path          path to scan.
     * @param includeSubDir if <code>true</code> all subdirectory are also scanned.
     * @param includeJar    if <code>true</code> all JAR files are also scanned
     * @return set of found class.
     */
    public static @NonNull HashSet<String> findClassNamesInPath(final String path, final boolean includeSubDir, final boolean includeJar) {
        return findClassNamesInPath(path, ClassUtil.getQualifiedNameFromPath(path), includeSubDir, includeJar);
    }

    /**
     * This method finds all classes that are located in the specified directory.<br>
     *
     * @param path          path to scan.
     * @param packageName   package name prefix
     * @param includeSubDir if <code>true</code> all subdirectory are also scanned.
     * @return set of found class.
     */
    public static @NonNull HashSet<String> findClassNamesInPath(final String path, final String packageName, final boolean includeSubDir) {
        final HashSet<String> classes = new HashSet<>();

        findClassNamesInPath(path, packageName, includeSubDir, true, classes);

        return classes;
    }

    /**
     * This method finds all classes that are located in the specified directory.<br>
     *
     * @param path          path to scan.
     * @param packageName   package name prefix
     * @param includeSubDir if <code>true</code> all subdirectory are also scanned.
     * @param includeJar    if <code>true</code> all JAR files are also scanned
     * @return set of found class.
     */
    public static @NonNull HashSet<String> findClassNamesInPath(final String path, final String packageName, final boolean includeSubDir, final boolean includeJar) {
        final HashSet<String> classes = new HashSet<>();

        findClassNamesInPath(path, packageName, includeSubDir, includeJar, classes);

        return classes;
    }

    /**
     * This method finds all classes that are located in the specified directory.<br>
     *
     * @param path          path to scan.
     * @param packageName   package name prefix
     * @param includeSubDir if <code>true</code> all subdirectory are also scanned.
     * @param classes       save found classes here
     */
    public static void findClassNamesInPath(final String path, final String packageName, final boolean includeSubDir, final Set<String> classes) {
        findClassNamesInPath(path, packageName, includeSubDir, true, classes);
    }

    /**
     * This method finds all classes that are located in the specified directory.<br>
     *
     * @param path          path to scan.
     * @param packageName   package name prefix
     * @param includeSubDir if <code>true</code> all subdirectory are also scanned.
     * @param includeJar    if <code>true</code> all JAR files are also scanned
     * @param classes       save found classes here
     */
    public static void findClassNamesInPath(final String path, final String packageName, final boolean includeSubDir, final boolean includeJar, final Set<String> classes) {
        final File dir = new File(path);
        final String qualifiedName;

        if (StringUtil.isEmpty(packageName))
            qualifiedName = "";
        else
            qualifiedName = packageName + '.';

        if (dir.isDirectory()) {
            if (includeSubDir)
                findClassNamesRecursive(dir, includeJar, classes, qualifiedName);
            else
                for (final File file : Objects.requireNonNull(dir.listFiles()))
                    findClassNameInFile(file, includeJar, classes, qualifiedName);
        }
        else
            findClassNameInFile(dir, classes, qualifiedName);
    }

    private static void findClassNamesRecursive(final @NonNull File directory, final boolean includeJar, final Set<String> classSet, final String qualifiedName) {
        for (final File childFile : Objects.requireNonNull(directory.listFiles())) {
            final String childFilename = childFile.getName();

            // files or directories starting with "." aren't allowed
            if (!childFilename.startsWith(".")) {
                if (childFile.isDirectory())
                    findClassNamesRecursive(childFile, includeJar, classSet, qualifiedName + childFilename + '.');
                else
                    findClassNameInFile(childFile, includeJar, classSet, qualifiedName);
            }
        }
    }

    /**
     * Search for all classes in the specified file
     */
    public static void findClassNameInFile(final @NonNull File file, final boolean includeJar, final Set<String> classSet, final String qualifiedNamePrefix) {
        final String fileName = file.getPath();
        if (FileUtil.getFileExtension(fileName, false).equalsIgnoreCase("jar")) {
            if (includeJar)
                findClassNamesInJAR(fileName, classSet);
        }
        else
            addClassFileName(file.getName(), classSet, qualifiedNamePrefix);
    }

    /**
     * Search for all classes in the specified file
     */
    public static void findClassNameInFile(final File file, final Set<String> classSet, final String qualifiedNamePrefix) {
        findClassNameInFile(file, true, classSet, qualifiedNamePrefix);
    }

    /**
     * Search for all classes in the JAR file
     */
    public static void findClassNamesInJAR(final String fileName, final Set<String> classSet) {
        final JarFile jarFile;

        try {
            jarFile = new JarFile(new File(fileName), true, ZipFile.OPEN_READ, Runtime.version());
        }
        catch (final IOException e) {
            LOGGER.log(ERROR, "Cannot open " + fileName + ".", e);
            return;
        }

        final Enumeration<JarEntry> entries = jarFile.entries();
        while (entries.hasMoreElements()) {
            final JarEntry jarEntry = entries.nextElement();

            if (!jarEntry.isDirectory())
                addClassFileName(jarEntry.getName(), classSet, "");
        }

        try {
            jarFile.close();
        }
        catch (final IOException e) {
            // ignore
        }
    }

    /**
     * Search for all classes in the JAR file
     */
    public static @NonNull Set<String> findClassNamesInJAR(final String fileName) {
        final HashSet<String> result = new HashSet<>();

        findClassNamesInJAR(fileName, result);

        return result;
    }

    private static void addClassFileName(final String fileName, final Set<String> classSet, final String prefix) {
        final String simpleClassName = filenameToClassname(fileName);

        if (simpleClassName != null)
            classSet.add(prefix + simpleClassName);
    }

    /**
     * This method checks and transforms the filename of a potential {@link Class} given by <code>fileName</code>.
     *
     * @param fileName is the filename.
     * @return the according Java {@link Class#getName() class-name} for the given <code>fileName</code> if it is a
     * class-file that is no anonymous {@link Class}, else <code>null</code>.
     */
    public static @Nullable String filenameToClassname(final @NonNull String fileName) {
        // class file?
        if (fileName.toLowerCase().endsWith(".class"))
            // remove ".class" extension and fix classname
            return fixClassName(fileName.substring(0, fileName.length() - 6));

        return null;
    }

    /**
     * This method checks and transforms the filename of a potential {@link Class} given by <code>fileName</code>.<br>
     * Code written by Jorg Hohwiller for the m-m-m project (<a href="https://m-m-m.sourceforge.net">https://m-m-m.sourceforge.net</a>)
     *
     * @param fileName is the filename.
     * @return the according Java {@link Class#getName() class-name} for the given <code>fileName</code> if it is a
     * class-file that is no anonymous {@link Class}, else <code>null</code>.
     */
    public static @Nullable String fixClassName(final @NonNull String fileName) {
        // replace path separator by package separator
        final String result = fileName.replace('/', '.');

        // handle inner classes…
        final int lastDollar = result.lastIndexOf('$');
        if (lastDollar > 0) {
            final char innerChar = result.charAt(lastDollar + 1);
            // ignore anonymous inner class
            if ((innerChar >= '0') && (innerChar <= '9'))
                return null;

            // TODO: check we really don't need to replace '$' by '.'
            // return result.replace('$', '.');
        }

        return result;
    }

    /**
     * Find the file (.jar or .class usually) that hosts this class.
     *
     * @param fullClassName The class name to look for.
     * @return The File that contains this class.
     * It will return <code>null</code> if the class was not loaded from a file or for any
     * other error.
     */
    public static @Nullable File getFile(final String fullClassName) {
        final String className = ClassUtil.getBaseClassName(fullClassName);

        try {
            final Class<?> clazz = findClass(className);

            URL classUrl = clazz.getResource(clazz.getSimpleName() + ".class");
            if (classUrl == null)
                classUrl = clazz.getResource(clazz.getName() + ".class");

            final URLConnection connection = Objects.requireNonNull(classUrl).openConnection();

            if (connection instanceof JarURLConnection)
                return new File(((JarURLConnection) connection).getJarFileURL().toURI());
            // if (connection instanceof FileURLConnection)
            // return new File(classUrl.toURI());
            // try from URI
            return new File(classUrl.toURI());
        }
        catch (final Exception e) {
            // ignore
            if (LOGGER.isLoggable(WARNING))
                LOGGER.log(WARNING, e.getLocalizedMessage(), e); // TODO: replace with better message
        }

        return null;
    }
}
