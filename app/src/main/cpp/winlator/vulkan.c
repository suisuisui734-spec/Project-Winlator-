#include <vulkan/vulkan.h>

#include <jni.h>
#include <dlfcn.h>
#include <android/log.h>
#include <sys/stat.h>
#include <unistd.h>
#include <stdlib.h>
#include <string.h>
#include <fcntl.h>
#include <android/api-level.h>
#include "../adrenotools/include/adrenotools/driver.h"

#define LOG_TAG "System.out"
#define printf(...) __android_log_print(ANDROID_LOG_DEBUG, LOG_TAG, __VA_ARGS__)

VkInstance instance;
VkPhysicalDevice physicalDevice = VK_NULL_HANDLE;
PFN_vkGetPhysicalDeviceProperties getPhysicalDeviceProperties;
PFN_vkEnumerateDeviceExtensionProperties enumerateDeviceExtensionProperties;
PFN_vkEnumeratePhysicalDevices enumeratePhysicalDevices;
PFN_vkDestroyInstance destroyInstance;

static void *vulkan_handle = NULL;


static char *get_native_library_dir(JNIEnv *env, jobject context) {
    char *native_libdir = NULL;

    if (context != NULL) {
        jclass class_ = (*env)->FindClass(env,"com/winlator/cmod/core/AppUtils");
        jmethodID getNativeLibraryDir = (*env)->GetStaticMethodID(env, class_, "getNativeLibDir",
                                                               "(Landroid/content/Context;)Ljava/lang/String;");
        jstring nativeLibDir = (jstring)(*env)->CallStaticObjectMethod(env, class_,
                                                                     getNativeLibraryDir,
                                                                     context);
        if (nativeLibDir)
            native_libdir = (char *)(*env)->GetStringUTFChars(env, nativeLibDir, NULL);
    }

    return native_libdir;
}

static char *get_driver_path(JNIEnv *env, jobject context, const char *driver_name) {
    char *driver_path = NULL;
    char *absolute_path = NULL;

    jclass contextWrapperClass = (*env)->FindClass(env, "android/content/ContextWrapper");
    jmethodID  getFilesDir = (*env)->GetMethodID(env, contextWrapperClass, "getFilesDir", "()Ljava/io/File;");
    jobject  filesDirObj = (*env)->CallObjectMethod(env, context, getFilesDir);
    jclass fileClass = (*env)->GetObjectClass(env, filesDirObj);
    jmethodID getAbsolutePath = (*env)->GetMethodID(env, fileClass, "getAbsolutePath", "()Ljava/lang/String;");
    jstring absolutePath = (jstring)(*env)->CallObjectMethod(env,filesDirObj,
                                                             getAbsolutePath);

    if (absolutePath) {
        absolute_path = (char *)(*env)->GetStringUTFChars(env,absolutePath, NULL);
        asprintf(&driver_path, "%s/contents/adrenotools/%s/", absolute_path, driver_name);
        (*env)->ReleaseStringUTFChars(env,absolutePath, absolute_path);
    }

    return driver_path;
}

static int clear_pending_jni_exception(JNIEnv *env, const char *operation) {
    if (!(*env)->ExceptionCheck(env))
        return 0;

    (*env)->ExceptionDescribe(env);
    (*env)->ExceptionClear(env);
    printf("JNI exception while %s; falling back to the Android system Vulkan loader", operation);
    return 1;
}

static char *get_library_name(JNIEnv *env, jobject context, const char *driver_name) {
    char *library_name = NULL;
    const char *library_name_chars = NULL;
    jclass manager_class = NULL;
    jobject manager_obj = NULL;
    jstring driver_name_string = NULL;
    jstring library_name_string = NULL;
    jmethodID constructor = NULL;
    jmethodID get_library_name = NULL;

    if (env == NULL || context == NULL || driver_name == NULL)
        return NULL;

    manager_class = (*env)->FindClass(env, "com/winlator/cmod/contents/AdrenotoolsManager");
    if (manager_class == NULL || clear_pending_jni_exception(env, "finding AdrenotoolsManager"))
        goto failed;

    constructor = (*env)->GetMethodID(env, manager_class, "<init>", "(Landroid/content/Context;)V");
    if (constructor == NULL || clear_pending_jni_exception(env, "resolving AdrenotoolsManager constructor"))
        goto failed;

    manager_obj = (*env)->NewObject(env, manager_class, constructor, context);
    if (manager_obj == NULL || clear_pending_jni_exception(env, "creating AdrenotoolsManager"))
        goto failed;

    get_library_name = (*env)->GetMethodID(
            env, manager_class, "getLibraryName", "(Ljava/lang/String;)Ljava/lang/String;");
    if (get_library_name == NULL || clear_pending_jni_exception(env, "resolving getLibraryName"))
        goto failed;

    driver_name_string = (*env)->NewStringUTF(env, driver_name);
    if (driver_name_string == NULL || clear_pending_jni_exception(env, "creating driver ID string"))
        goto failed;

    library_name_string = (jstring)(*env)->CallObjectMethod(
            env, manager_obj, get_library_name, driver_name_string);
    if (clear_pending_jni_exception(env, "reading custom driver metadata"))
        goto failed;

    if (library_name_string != NULL) {
        library_name_chars = (*env)->GetStringUTFChars(env, library_name_string, NULL);
        if (library_name_chars == NULL || clear_pending_jni_exception(env, "reading custom driver library name"))
            goto failed;

        library_name = strdup(library_name_chars);
    }

    goto cleanup;

failed:
    clear_pending_jni_exception(env, "resolving custom driver library name");

cleanup:
    if (library_name_chars != NULL && library_name_string != NULL)
        (*env)->ReleaseStringUTFChars(env, library_name_string, library_name_chars);
    if (library_name_string != NULL)
        (*env)->DeleteLocalRef(env, library_name_string);
    if (driver_name_string != NULL)
        (*env)->DeleteLocalRef(env, driver_name_string);
    if (manager_obj != NULL)
        (*env)->DeleteLocalRef(env, manager_obj);
    if (manager_class != NULL)
        (*env)->DeleteLocalRef(env, manager_class);

    return library_name;
}

static void init_original_vulkan() {
    vulkan_handle = dlopen("/system/lib64/libvulkan.so", RTLD_LOCAL | RTLD_NOW);
}

static void init_vulkan(JNIEnv *env, jobject context, const char *driver_name) {
    char *tmpdir = NULL;
    char *library_name = NULL;
    char *native_library_dir = NULL;
    const char *driver_path = context != NULL
            ? get_driver_path(env, context, driver_name)
            : NULL;

    if (driver_path == NULL || access(driver_path, F_OK) != 0) {
        // Missing custom driver: fall back to the Android system Vulkan loader.
        init_original_vulkan();
        return;
    }

    library_name = get_library_name(env, context, driver_name);
    if (library_name == NULL || library_name[0] == '\0') {
        // Missing or invalid custom-driver metadata must not reach adrenotools.
        free(library_name);
        init_original_vulkan();
        return;
    }

    native_library_dir = get_native_library_dir(env, context);
    if (native_library_dir == NULL) {
        // Incomplete custom-driver configuration must not pass invalid paths to adrenotools.
        free(library_name);
        init_original_vulkan();
        return;
    }

    if (asprintf(&tmpdir, "%s%s", driver_path, "temp") >= 0 && tmpdir != NULL) {
        mkdir(tmpdir, S_IRWXU | S_IRWXG);
    }

    vulkan_handle = adrenotools_open_libvulkan(
            RTLD_LOCAL | RTLD_NOW,
            ADRENOTOOLS_DRIVER_CUSTOM,
            tmpdir,
            native_library_dir,
            driver_path,
            library_name,
            NULL,
            NULL
    );
    if (vulkan_handle == NULL) {
        init_original_vulkan();
    }
}

static VkResult create_instance(jstring driverName, JNIEnv *env, jobject context) {
    VkResult result;
    VkInstanceCreateInfo create_info = {};
    char *driver_name = NULL;

    if (driverName != NULL)
        driver_name = (char *)(*env)->GetStringUTFChars(env, driverName, NULL);

    if (driver_name && strcmp(driver_name, "System"))
        init_vulkan(env, context, driver_name);
    else
        init_original_vulkan();

    if (!vulkan_handle)
        return VK_ERROR_INITIALIZATION_FAILED;

    PFN_vkGetInstanceProcAddr gip = (PFN_vkGetInstanceProcAddr)dlsym(vulkan_handle, "vkGetInstanceProcAddr");
    PFN_vkCreateInstance createInstance = (PFN_vkCreateInstance)dlsym(vulkan_handle, "vkCreateInstance");
    PFN_vkEnumerateInstanceVersion enumerateInstanceVersion = (PFN_vkEnumerateInstanceVersion)dlsym(vulkan_handle, "vkEnumerateInstanceVersion");

    if (!gip || !createInstance || !enumerateInstanceVersion)
        return VK_ERROR_INITIALIZATION_FAILED;

    int apiLevel = android_get_device_api_level();

    VkApplicationInfo app_info = {};
    app_info.sType = VK_STRUCTURE_TYPE_APPLICATION_INFO;
    app_info.pApplicationName = "Winlator";
    app_info.applicationVersion = VK_MAKE_VERSION(1, 0, 0);
    app_info.pEngineName = "Winlator";
    app_info.engineVersion = VK_MAKE_VERSION(1, 0, 0);
    if (apiLevel > 32)
        app_info.apiVersion = VK_API_VERSION_1_0;
    else
        enumerateInstanceVersion(&app_info.apiVersion);

    create_info.sType = VK_STRUCTURE_TYPE_INSTANCE_CREATE_INFO;
    create_info.pNext = NULL;
    create_info.flags = 0;
    create_info.pApplicationInfo = &app_info;
    create_info.enabledLayerCount = 0;
    create_info.enabledExtensionCount = 0;

    result = createInstance(&create_info, NULL, &instance);

    if (result != VK_SUCCESS)
        return result;

    getPhysicalDeviceProperties = (PFN_vkGetPhysicalDeviceProperties)gip(instance, "vkGetPhysicalDeviceProperties");
    destroyInstance = (PFN_vkDestroyInstance)gip(instance, "vkDestroyInstance");
    enumerateDeviceExtensionProperties = (PFN_vkEnumerateDeviceExtensionProperties)gip(instance, "vkEnumerateDeviceExtensionProperties");
    enumeratePhysicalDevices = (PFN_vkEnumeratePhysicalDevices)gip(instance, "vkEnumeratePhysicalDevices");

    if (!getPhysicalDeviceProperties || !destroyInstance || !enumerateDeviceExtensionProperties || !enumeratePhysicalDevices)
        return VK_ERROR_INITIALIZATION_FAILED;

    return VK_SUCCESS;
}

static VkResult enumerate_physical_devices() {
    VkResult result;
    uint32_t deviceCount;

    result = enumeratePhysicalDevices(instance, &deviceCount, NULL);

    if (result != VK_SUCCESS)
        return result;

    if (deviceCount < 1)
        return VK_ERROR_INITIALIZATION_FAILED;

    VkPhysicalDevice *pdevices = malloc(sizeof(VkPhysicalDevice) * deviceCount);
    if (!pdevices)
        return VK_ERROR_OUT_OF_HOST_MEMORY;

    result = enumeratePhysicalDevices(instance, &deviceCount, pdevices);

    if (result != VK_SUCCESS)
        return result;

    physicalDevice = pdevices[0];

    if (physicalDevice == VK_NULL_HANDLE)
        return VK_ERROR_INITIALIZATION_FAILED;

    return VK_SUCCESS;
}

JNIEXPORT jstring JNICALL
Java_com_winlator_cmod_core_GPUInformation_getVulkanVersion(JNIEnv *env, jclass obj, jstring driverName, jobject context) {
    VkPhysicalDeviceProperties props = {};
    char *driverVersion;

    if  (create_instance(driverName, env, context) != VK_SUCCESS) {
        printf("Failed to create instance");
        return (*env)->NewStringUTF(env, "Unknown");
    }

    if (enumerate_physical_devices() != VK_SUCCESS) {
        printf("Failed to query physical devices");
        return (*env)->NewStringUTF(env, "Unknown");
    }

    getPhysicalDeviceProperties(physicalDevice, &props);
    uint32_t api_version_major = VK_VERSION_MAJOR(props.apiVersion);
    uint32_t api_version_minor = VK_VERSION_MINOR(props.apiVersion);
    uint32_t api_version_patch = VK_VERSION_PATCH(props.apiVersion);
    asprintf(&driverVersion, "%d.%d.%d", api_version_major, api_version_minor, api_version_patch);

    destroyInstance(instance, NULL);

    if (vulkan_handle)
        dlclose(vulkan_handle);

    return (*env)->NewStringUTF(env, driverVersion);
}

JNIEXPORT jint JNICALL
Java_com_winlator_cmod_core_GPUInformation_getVendorID(JNIEnv *env, jclass obj, jstring driverName, jobject context) {
    VkPhysicalDeviceProperties props = {};
    uint32_t vendorID;

    if  (create_instance(driverName, env, context) != VK_SUCCESS) {
        printf("Failed to create instance");
        return 0;
    }

    if (enumerate_physical_devices() != VK_SUCCESS) {
        printf("Failed to query physical devices");
        return 0;
    }

    getPhysicalDeviceProperties(physicalDevice, &props);
    vendorID = props.vendorID;

    destroyInstance(instance, NULL);

    if (vulkan_handle)
        dlclose(vulkan_handle);

    return vendorID;
}


JNIEXPORT jstring JNICALL
Java_com_winlator_cmod_core_GPUInformation_getRenderer(JNIEnv *env, jclass obj, jstring driverName, jobject context) {
    VkPhysicalDeviceProperties props = {};
    char *renderer;


    if  (create_instance(driverName, env, context) != VK_SUCCESS) {
        printf("Failed to create instance");
        return (*env)->NewStringUTF(env, "Unknown");
    }

    if (enumerate_physical_devices() != VK_SUCCESS) {
        printf("Failed to query physical devices");
        return (*env)->NewStringUTF(env, "Unknown");
    }

    getPhysicalDeviceProperties(physicalDevice, &props);
    asprintf(&renderer, "%s", props.deviceName);

    destroyInstance(instance, NULL);

    if (vulkan_handle)
        dlclose(vulkan_handle);

    return (*env)->NewStringUTF(env, renderer);
}

JNIEXPORT jobjectArray JNICALL
Java_com_winlator_cmod_core_GPUInformation_enumerateExtensions(JNIEnv *env, jclass obj, jstring driverName, jobject context) {
    jobjectArray extensions;
    VkResult result;
    uint32_t extensionCount;

    if  (create_instance(driverName, env, context) != VK_SUCCESS) {
        printf("Failed to create instance");
        return (*env)->NewObjectArray(env, 0, (*env)->FindClass(env, "java/lang/String"), NULL);
    }

    if (enumerate_physical_devices() != VK_SUCCESS) {
        printf("Failed to query physical devices");
        return (*env)->NewObjectArray(env, 0, (*env)->FindClass(env, "java/lang/String"), NULL);
    }

    result = enumerateDeviceExtensionProperties(physicalDevice, NULL, &extensionCount, NULL);

    if (result != VK_SUCCESS || extensionCount < 1) {
        printf("Failed to query extension count");
        return (*env)->NewObjectArray(env, 0, (*env)->FindClass(env, "java/lang/String"), NULL);
    }    
    
    VkExtensionProperties *extensionProperties = malloc(sizeof(VkExtensionProperties) * extensionCount);
    enumerateDeviceExtensionProperties(physicalDevice, NULL, &extensionCount,
                                       extensionProperties);

    if (result != VK_SUCCESS) {
        printf("Failed to query extensions");
        return (*env)->NewObjectArray(env, 0, (*env)->FindClass(env, "java/lang/String"), NULL);
    }

    extensions = (jobjectArray) (*env)->NewObjectArray(env, extensionCount,
                                                       (*env)->FindClass(env, "java/lang/String"),
                                                       NULL);
    for (int i = 0; i < extensionCount; i++) {
        (*env)->SetObjectArrayElement(env, extensions, i,
                                      (*env)->NewStringUTF(env, extensionProperties[i].extensionName));
    }

    destroyInstance(instance, NULL);

    if (vulkan_handle)
        dlclose(vulkan_handle);

    return extensions;
}
