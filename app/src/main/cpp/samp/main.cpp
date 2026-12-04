
#include <jni.h>
#include <pthread.h>
#include <syscall.h>
#include <cstdio>
#include <cstdarg>
#include <cstring>
#include <string>
#include <cinttypes>
#include <dlfcn.h>

#include "main.h"
#include "game/game.h"
#include "net/netgame.h"
#include "gui/gui.h"
#include "playertags.h"
#include "audiostream.h"
#include "java/jniutil.h"
#include "StackTrace.h"
#include "voice_new/Plugin.h"
#include "vendor/armhook/patch.h"
#include "vendor/str_obfuscator/str_obfuscator.hpp"
#include "settings.h"
#include "crashlytics.h"
#include "game/multitouch.h"
#include "util/CUtil.h"

// Monarca Roleplay

JavaVM* javaVM = nullptr;

char* g_pszStorage = nullptr;

UI* pUI = nullptr;
CGame* pGame = nullptr;
CNetGame* pNetGame = nullptr;
CPlayerTags* pPlayerTags = nullptr;
CSnapShotHelper* pSnapShotHelper = nullptr;
CAudioStream* pAudioStream = nullptr;
CJavaWrapper* pJavaWrapper = nullptr;
CSettings* pSettings = nullptr;

MaterialTextGenerator* pMaterialTextGenerator = nullptr;

bool bDebug = false;
bool bGameInited = false;
bool bNetworkInited = false;

uintptr_t g_libGTASA = 0;
uintptr_t g_libSAMP = 0;

void ApplyGlobalPatches();
void ApplyPatches_level0();
void ApplyMultiTouchPatches();
void InstallGlobalHooks();
void InstallSpecialHooks();
void InitRenderWareFunctions();
void SetUpGLHooks();
void FLog(const char* fmt, ...);

int work = 0;

void ReadSettingFile()
{
    if (pSettings)
        return;

    if (!g_pszStorage || !g_pszStorage[0])
    {
        FLog("Monarca: Storage not ready");
        return;
    }

    FLog("Monarca: Reading settings");

    pSettings = new CSettings();

    FLog("Monarca: Settings initialized");
}

int hashing(const char* str)
{
    if (!str)
        return 100;

    uint32_t hash = 5381;

    while (*str)
    {
        hash = hash * 33u +
            static_cast<unsigned char>(*str++);

        if (hash > 0x7FFFFFFFu)
            hash = 100;
    }

    return static_cast<int>(hash);
}

void DoDebugLoop()
{
}

void DoDebugStuff()
{
    if (!pGame)
        return;

    auto player = pGame->FindPlayerPed();

    if (!player || !player->m_pPed)
        return;

    RwMatrix mat =
        player->m_pPed->GetMatrix().ToRwMatrix();

    for (int i = 0; i < 100; i++)
    {
        pGame->NewPlayer(
            i,
            mat.pos.x + i,
            mat.pos.y,
            mat.pos.z,
            0.0f,
            false,
            false
        );
    }
}

void DoInitStuff()
{
    if (!pGame || !pUI || !pSettings)
        return;

    if (!bGameInited)
    {
        FLog("Monarca: Initializing player tags");
        pPlayerTags = new CPlayerTags();

        FLog("Monarca: Initializing snapshots");
        pSnapShotHelper = new CSnapShotHelper();

        FLog("Monarca: Initializing materials");
        pMaterialTextGenerator =
            new MaterialTextGenerator();

        FLog("Monarca: Initializing audio");
        pAudioStream = new CAudioStream();
        pAudioStream->Initialize();

        FLog("Monarca: Initializing interface");

        if (pUI->splashscreen())
            pUI->splashscreen()->setVisible(false);

        if (pUI->chat())
            pUI->chat()->setVisible(true);

        if (pUI->buttonpanel())
            pUI->buttonpanel()->setVisible(true);

        FLog("Monarca: Initializing game");

        pGame->Initialize();
        pGame->SetMaxStats();
        pGame->ToggleThePassingOfTime(false);

        if (bDebug)
        {
            CCamera::SetBehindPlayer();
            pGame->DisplayHUD(true);
            pGame->EnableClock(false);
            DoDebugStuff();
        }

        bGameInited = true;

        FLog("Monarca: Game initialized");
    }

    if (!bNetworkInited && !bDebug)
    {
        auto& settings = pSettings->Get();

        FLog("Monarca: Connecting to server");

        pNetGame = new CNetGame(
            settings.szHost,
            settings.iPort,
            settings.szNickName,
            settings.szPassword
        );

        bNetworkInited = true;

        FLog("Monarca: Network initialized");
    }
}

extern "C"
{
    JNIEXPORT void JNICALL
    Java_com_samp_mobile_game_SAMP_initializeSAMP(
        JNIEnv* pEnv, jobject thiz)
    {
        if (!pEnv || !thiz)
            return;

        pJavaWrapper = new CJavaWrapper(pEnv, thiz);

        FLog("Monarca: Java wrapper initialized");
    }

    JNIEXPORT void JNICALL
    Java_com_samp_mobile_game_SAMP_onInputEnd(
        JNIEnv* pEnv, jobject thiz, jbyteArray str)
    {
        if (pUI && pUI->keyboard() && str)
        {
            pUI->keyboard()->sendForGB(
                pEnv, thiz, str);
        }
    }

    JNIEXPORT void JNICALL
    Java_com_samp_mobile_game_SAMP_onEventBackPressed(
        JNIEnv* pEnv, jobject thiz)
    {
        if (pSettings && pJavaWrapper)
        {
            if (pSettings->Get().iAndroidKeyboard)
                pJavaWrapper->HideKeyboard();
        }
    }

    JNIEXPORT void JNICALL
    Java_com_samp_mobile_game_ui_dialog_DialogManager_sendDialogResponse(
        JNIEnv* pEnv,
        jobject thiz,
        jint i3,
        jint i,
        jint i2,
        jbyteArray str)
    {
        if (!pEnv || !str || !pNetGame)
            return;

        jsize length = pEnv->GetArrayLength(str);

        jbyte* pMsg =
            pEnv->GetByteArrayElements(str, nullptr);

        if (!pMsg)
            return;

        std::string szStr(
            reinterpret_cast<char*>(pMsg), length);

        pNetGame->SendDialogResponse(
            i, i3, i2, (char*)szStr.c_str());

        pEnv->ReleaseByteArrayElements(
            str, pMsg, JNI_ABORT);
    }
}

void MainLoop()
{
    if (!pGame || !pUI)
        return;

    if (pGame->bIsGameExiting)
        return;

    if (!pSettings)
    {
        ReadSettingFile();

        if (!pSettings)
            return;
    }

    DoInitStuff();

    if (bDebug)
        DoDebugLoop();

    if (pNetGame)
        pNetGame->Process();

    if (pAudioStream)
        pAudioStream->Process();
}

void InitGui()
{
    if (pUI)
        return;

    if (!g_pszStorage || !g_pszStorage[0])
    {
        FLog("Monarca ERROR: GUI storage unavailable");
        return;
    }

    if (!pSettings)
        ReadSettingFile();

    if (!pSettings)
        return;

    FLog("Monarca: Loading voice plugin");

    Plugin::OnPluginLoad();
    Plugin::OnSampLoad();

    std::string font_path = g_pszStorage;

    if (font_path.back() != '/')
        font_path += "/";

    font_path += "SAMP/fonts/";
    font_path += FONT_NAME;

    FLog("Monarca: Creating GUI");

    pUI = new UI(
        ImVec2(
            RsGlobal->maximumWidth,
            RsGlobal->maximumHeight
        ),
        font_path.c_str()
    );

    pUI->initialize();
    pUI->performLayout();

    FLog("Monarca: GUI initialized");
}

jint JNI_OnLoad(JavaVM* vm, void* reserved)
{
    javaVM = vm;

    LOGI("Monarca: Native library loaded");

    g_libGTASA = CUtil::FindLib("libGTASA.so");

    if (!g_libGTASA)
    {
        LOGE("Monarca: libGTASA not found");
        return JNI_ERR;
    }

    g_libSAMP = CUtil::FindLib("libsamp.so");

    if (!g_libSAMP)
    {
        LOGE("Monarca: libsamp not found");
        return JNI_ERR;
    }

    firebase::crashlytics::Initialize();

    FLog("libGTASA: 0x%" PRIxPTR, g_libGTASA);
    FLog("libsamp: 0x%" PRIxPTR, g_libSAMP);

    FLog("Monarca: Initializing hooks");
    CHook::InitHookStuff();

    FLog("Monarca: Installing special hooks");
    InstallSpecialHooks();

    FLog("Monarca: Applying patches");
    ApplyPatches_level0();

    FLog("Monarca: Initializing RenderWare");
    InitRenderWareFunctions();

    FLog("Monarca: Initializing multitouch");
    MultiTouch::initialize();

    FLog("Monarca: Creating game instance");
    pGame = new CGame();

    FLog("Monarca: Native initialization complete");

    return JNI_VERSION_1_6;
}

uint32_t GetTickCount()
{
    return CTimer::m_snTimeInMillisecondsNonClipped;
}

static FILE* OpenMonarcaLog(
    const char* filename,
    const char* mode)
{
    if (!g_pszStorage || !g_pszStorage[0])
        return nullptr;

    std::string path = g_pszStorage;

    if (path.back() != '/')
        path += "/";

    path += filename;

    return fopen(path.c_str(), mode);
}

void FLog(const char* fmt, ...)
{
    char buffer[1024] = {};

    va_list arg;
    va_start(arg, fmt);
    vsnprintf(buffer, sizeof(buffer), fmt, arg);
    va_end(arg);

    LOGI("%s", buffer);

    FILE* file =
        OpenMonarcaLog("samp_log.txt", "a");

    if (file)
    {
        fprintf(file, "%s\n", buffer);
        fclose(file);
    }
}

void ChatLog(const char* fmt, ...)
{
    char buffer[1024] = {};

    va_list arg;
    va_start(arg, fmt);
    vsnprintf(buffer, sizeof(buffer), fmt, arg);
    va_end(arg);

    FILE* file =
        OpenMonarcaLog("chat_log.txt", "a");

    if (file)
    {
        fprintf(file, "%s\n", buffer);
        fclose(file);
    }
}

void MyLog(const char* fmt, ...)
{
    char buffer[1024] = {};

    va_list arg;
    va_start(arg, fmt);
    vsnprintf(buffer, sizeof(buffer), fmt, arg);
    va_end(arg);

    FLog("%s", buffer);
}

void MyLog2(const char* fmt, ...)
{
    char buffer[1024] = {};

    va_list arg;
    va_start(arg, fmt);
    vsnprintf(buffer, sizeof(buffer), fmt, arg);
    va_end(arg);

    if (pUI && pUI->chat())
        pUI->chat()->addDebugMessage(buffer);

    FLog("%s", buffer);
}

void LogVoice(const char* fmt, ...)
{
    char buffer[1024] = {};

    va_list arg;
    va_start(arg, fmt);
    vsnprintf(buffer, sizeof(buffer), fmt, arg);
    va_end(arg);

    __android_log_write(
        ANDROID_LOG_INFO, "AXL", buffer);

    std::string filename = "SAMP/";
    filename += SV::kLogFileName;

    FILE* file =
        OpenMonarcaLog(filename.c_str(), "a");

    if (file)
    {
        fprintf(file, "%s\n", buffer);
        fclose(file);
    }
}
