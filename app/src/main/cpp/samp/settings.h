
#include "main.h"
#include "settings.h"
#include "vendor/inih/cpp/INIReader.h"
#include "game/game.h"

#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <string>

extern CGame* pGame;

template <size_t N>
static void CopySetting(char (&dest)[N], const std::string& value)
{
    snprintf(dest, N, "%s", value.c_str());
}

CSettings::CSettings() : m_Settings{}
{
    FLog("Monarca: Loading settings");

    std::string path;

    if (g_pszStorage && g_pszStorage[0]) {
        path = g_pszStorage;

        if (path.back() != '/')
            path += "/";

        path += "SAMP/settings.ini";
    }

    INIReader reader(path.c_str());

    if (reader.ParseError() != 0) {
        FLog("Monarca: INI unavailable or invalid, using defaults");
    }

    char nickname[25];

    snprintf(nickname, sizeof(nickname),
        "Monarca_%d", rand() % 10000);

    // Client
    CopySetting(m_Settings.szNickName,
        reader.Get("client", "name", nickname));

    CopySetting(m_Settings.szHost,
        "51.83.49.125");

    CopySetting(m_Settings.szPassword,
        reader.Get("client", "password", ""));

    CopySetting(m_Settings.szVersion,
        reader.Get("client", "version", "0.3.7"));

    m_Settings.iPort = 24894;

    m_Settings.bAutoAim =
        reader.GetBoolean("client", "autoaim", false);

    // Debug
    m_Settings.bDebug = false;
    m_Settings.bOnline = true;

    // GUI
    CopySetting(m_Settings.szFont,
        reader.Get("gui", "Font", "Arial.ttf"));

    m_Settings.fFontSize =
        reader.GetReal("gui", "FontSize", 30.0f);

    m_Settings.iFontOutline =
        reader.GetInteger("gui", "FontOutline", 2);

    // Chat
    m_Settings.fChatPosX =
        reader.GetReal("gui", "ChatPosX", 325.0f);

    m_Settings.fChatPosY =
        reader.GetReal("gui", "ChatPosY", 25.0f);

    m_Settings.fChatSizeX =
        reader.GetReal("gui", "ChatSizeX", 1150.0f);

    m_Settings.fChatSizeY =
        reader.GetReal("gui", "ChatSizeY", 220.0f);

    m_Settings.iChatMaxMessages =
        reader.GetInteger("gui", "ChatMaxMessages", 9);

    // Spawn
    m_Settings.fSpawnScreenPosX =
        reader.GetReal("gui", "SpawnScreenPosX", 660.0f);

    m_Settings.fSpawnScreenPosY =
        reader.GetReal("gui", "SpawnScreenPosY", 950.0f);

    m_Settings.fSpawnScreenSizeX =
        reader.GetReal("gui", "SpawnScreenSizeX", 600.0f);

    m_Settings.fSpawnScreenSizeY =
        reader.GetReal("gui", "SpawnScreenSizeY", 100.0f);

    // Nametags
    m_Settings.fHealthBarWidth =
        reader.GetReal("gui", "HealthBarWidth", 60.0f);

    m_Settings.fHealthBarHeight =
        reader.GetReal("gui", "HealthBarHeight", 10.0f);

    // Scoreboard
    m_Settings.fScoreBoardSizeX =
        reader.GetReal("gui", "ScoreBoardSizeX", 846.0f);

    m_Settings.fScoreBoardSizeY =
        reader.GetReal("gui", "ScoreBoardSizeY", 614.0f);

    // Passenger
    m_Settings.bPassengerUseTexture =
        reader.GetBoolean("gui", "PassengerUseTexture", true);

    m_Settings.fPassengerTextureSize =
        reader.GetReal("gui", "PassengerTextureSize", 30.0f);

    m_Settings.fPassengerTextureX =
        reader.GetReal("gui", "PassengerTexturePosX", 120.0f);

    m_Settings.fPassengerTextureY =
        reader.GetReal("gui", "PassengerTexturePosY", 430.0f);

    m_Settings.iDialog =
        reader.GetBoolean("gui", "Dialog", true);

    // Voice
    m_Settings.bVoiceChatEnable =
        reader.GetBoolean("gui", "VoiceChatEnable", true);

    m_Settings.iVoiceChatKey =
        reader.GetInteger("gui", "VoiceChatKey", 66);

    m_Settings.fVoiceChatSize =
        reader.GetReal("gui", "VoiceChatSize", 30.0f);

    m_Settings.fVoiceChatPosX =
        reader.GetReal("gui", "VoiceChatPosX", 1520.0f);

    m_Settings.fVoiceChatPosY =
        reader.GetReal("gui", "VoiceChatPosY", 480.0f);

    // Additional settings
    m_Settings.iAndroidKeyboard =
        reader.GetBoolean("gui", "androidkeyboard", false);

    m_Settings.iFirstPerson =
        reader.GetBoolean("gui", "firstperson", true);

    m_Settings.iCutout =
        reader.GetBoolean("gui", "cutout", false);

    m_Settings.iFPSCounter =
        reader.GetBoolean("gui", "fps", false);

    m_Settings.iFPSCount =
        reader.GetInteger("gui", "FPSLimit", 60);

    m_Settings.iHPArmourText =
        reader.GetBoolean("gui", "hparmourtext", false);

    m_Settings.iOutfitGuns =
        reader.GetBoolean("gui", "outfitguns", false);

    m_Settings.iPCMoney =
        reader.GetBoolean("gui", "pcmoney", false);

    m_Settings.iRadarRect =
        reader.GetBoolean("gui", "radarrect", false);

    m_Settings.iSkyBox =
        reader.GetBoolean("gui", "skybox", false);

    m_Settings.iSnow =
        reader.GetBoolean("gui", "snow", false);

    // Validation
    if (!m_Settings.szNickName[0])
        CopySetting(m_Settings.szNickName, nickname);

    if (!m_Settings.szFont[0])
        CopySetting(m_Settings.szFont, "Arial.ttf");

    if (m_Settings.iFPSCount < 20 ||
        m_Settings.iFPSCount > 120)
        m_Settings.iFPSCount = 60;

    if (m_Settings.fFontSize < 10.0f ||
        m_Settings.fFontSize > 100.0f)
        m_Settings.fFontSize = 30.0f;

    if (m_Settings.iChatMaxMessages < 1 ||
        m_Settings.iChatMaxMessages > 20)
        m_Settings.iChatMaxMessages = 9;

    FLog("Monarca: Settings loaded");
    FLog("Monarca: Server %s:%d",
        m_Settings.szHost, m_Settings.iPort);
}

CSettings::~CSettings() = default;

const stSettings& CSettings::GetReadOnly()
{
    return m_Settings;
}

stSettings& CSettings::GetWrite()
{
    return m_Settings;
}
