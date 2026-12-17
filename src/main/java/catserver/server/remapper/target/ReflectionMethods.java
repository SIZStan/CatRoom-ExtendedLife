package catserver.server.remapper.target;

import catserver.server.remapper.*;
import com.cleanroommc.hackery.Reflection;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.ConcurrentHashMap;

public class ReflectionMethods {

    private static final ConcurrentHashMap<Field, String> fieldGetNameCache = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Method, String> methodGetNameCache = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Class<?>, String> simpleNameGetNameCache = new ConcurrentHashMap<>();

    // Class.forName
    public static Class<?> forName(String className) throws ClassNotFoundException {
        return forName(className, true, Reflection.getCallerClass(1).getClassLoader());
    }

    public static Class<?> forName(String className, boolean initialize, ClassLoader classLoader) throws ClassNotFoundException {
        if (ArrayHandle.isArray(className)) {
            try {
                ArrayHandle arrayHandle = new ArrayHandle(className);
                if (RemapRules.isNeedRemapClass(arrayHandle.originClassName)) {
                    String remapped = ReflectionTransformer.jarMapping.classes.getOrDefault(arrayHandle.originClassName.replace('.', '/'), arrayHandle.originClassName).replace('/', '.');
                    className = arrayHandle.arrayStart + remapped + arrayHandle.arrayEnd;
                }
            } catch (IllegalArgumentException e) {
                // ignored
            }
        } else {
            if (RemapRules.isNeedRemapClass(className)) {
                className = ReflectionTransformer.jarMapping.classes.getOrDefault(className.replace('.', '/'), className).replace('/', '.');
            }
        }

        return Class.forName(className, initialize, classLoader);
    }

    // Class.getSimpleName
    public static String getSimpleName(Class<?> inst) {
        if (!RemapUtils.isNeedRemapClass(inst, false)) return inst.getSimpleName();
        String cache = simpleNameGetNameCache.get(inst);
        if (cache != null) return cache;
        String[] name = RemapUtils.reverseMapExternal(inst).split("\\.");
        String retn = RemapUtils.fixSimpleName(inst.getSimpleName(), name[name.length - 1]);
        simpleNameGetNameCache.put(inst, retn);
        return retn;
    }

    // Class.getDeclaredField
    public static Field getDeclaredField(Class<?> inst, String name) throws NoSuchFieldException, SecurityException {
        if (RemapUtils.isNeedRemapClass(inst, false))
            name = ReflectionTransformer.remapper.mapFieldName(RemapUtils.reverseMap(inst), name, null);
        return inst.getDeclaredField(name);
    }

    // Class.getDeclaredMethod
    public static Method getDeclaredMethod(Class<?> inst, String name, Class<?>...parameterTypes) throws NoSuchMethodException, SecurityException {
        boolean remap = RemapUtils.isNeedRemapClass(inst, true);
        if (remap)
            name = RemapUtils.mapMethod(inst, name, parameterTypes);
        Class<?>[] parameters = parameterTypes == null ? new Class<?>[0] : parameterTypes;
        try {
            return inst.getDeclaredMethod(name, parameters);
        } catch (NoClassDefFoundError e) {
            throw new NoSuchMethodException(e.toString());
        } catch (NoSuchMethodException e) {
            // Plugin Class.forName can resolve a parameter type from a different loader than the one
            // that linked the target method. Names match; Class identity does not.
            if (!remap) {
                Method matched = matchByTypeName(inst, name, parameters);
                if (matched != null) return matched;
            }
            throw e;
        }
    }

    private static Method matchByTypeName(Class<?> inst, String name, Class<?>[] parameterTypes) {
        Method[] methods;
        try {
            methods = inst.getDeclaredMethods();
        } catch (NoClassDefFoundError e) {
            return null;
        }
        Method found = null;
        for (Method method : methods) {
            if (!method.getName().equals(name)) continue;
            Class<?>[] actual = method.getParameterTypes();
            if (actual.length != parameterTypes.length) continue;
            boolean namesMatch = true;
            for (int i = 0; i < actual.length; i++) {
                if (parameterTypes[i] == null || !actual[i].getName().equals(parameterTypes[i].getName())) {
                    namesMatch = false;
                    break;
                }
            }
            if (!namesMatch) continue;
            if (found != null) return null;
            found = method;
        }
        return found;
    }

    // Class.getDeclaredMethods
    public static Method[] getDeclaredMethods(Class<?> inst) {
        try {
            return inst.getDeclaredMethods();
        } catch (NoClassDefFoundError e) {
            return new Method[]{};
        }
    }

    // Class.getField
    public static Field getField(Class<?> inst, String name) throws NoSuchFieldException, SecurityException {
        if (RemapUtils.isNeedRemapClass(inst, true))
            name = RemapUtils.mapFieldName(inst, name);
        return inst.getField(name);
    }

    // Class.getMethod
    public static Method getMethod(Class<?> inst, String name, Class<?>...parameterTypes) throws NoSuchMethodException, SecurityException {
        if (RemapUtils.isNeedRemapClass(inst, true))
            name = RemapUtils.mapMethod(inst, name, parameterTypes);
        try {
            return inst.getMethod(name, parameterTypes);
        } catch (NoClassDefFoundError e) {
            throw new NoSuchMethodException(e.toString());
        }
        
    }

    // Field.getName
    public static String getName(Field field) {
        if (!RemapUtils.isNeedRemapClass(field.getDeclaringClass(), false)) return field.getName();
        String cache = fieldGetNameCache.get(field);
        if (cache != null) return cache;
        String retn = RemapUtils.reverseFiled(field);
        fieldGetNameCache.put(field, retn);
        return retn;
    }

    // Method.getName
    public static String getName(Method method) {
        if (!RemapUtils.isNeedRemapClass(method.getDeclaringClass(), true)) return method.getName();
        String cache = methodGetNameCache.get(method);
        if (cache != null) return cache;
        String retn = RemapUtils.reverseMethodName(method);
        methodGetNameCache.put(method, retn);
        return retn;
    }

    // ClassLoader.loadClass
    public static Class<?> loadClass(ClassLoader inst, String className) throws ClassNotFoundException {
        if (RemapRules.isNeedRemapClass(className) || className.startsWith("net.minecraft."))
            className = RemapUtils.fixPackageAndMapClass(className.replace('.', '/')).replace('/', '.');
        return inst.loadClass(className);
    }
}
