
#include "TextureDatabaseRuntime.h"
#include "../vendor/armhook/patch.h"

#include <GLES2/gl2.h>
#include <cstdio>
#include <cstring>
#include <string>

extern char* g_pszStorage;
extern void FLog(const char* fmt, ...);

namespace {

bool HasExtension(const char* extensions,
                  const char* name)
{
    if (!extensions || !name)
        return false;

    size_t length = strlen(name);
    const char* pos = extensions;

    while ((pos = strstr(pos, name)))
    {
        bool start = pos == extensions ||
                     pos[-1] == ' ';

        bool end = pos[length] == '\0' ||
                   pos[length] == ' ';

        if (start && end)
            return true;

        pos += length;
    }

    return false;
}

bool FileExists(const std::string& path)
{
    FILE* file = fopen(path.c_str(), "rb");

    if (!file)
        return false;

    bool valid = fgetc(file) != EOF;

    fclose(file);
    return valid;
}

const char* FormatName(TextureDatabaseFormat format)
{
    switch (format)
    {
        case DF_DXT: return "dxt";
        case DF_ETC: return "etc";
        case DF_PVR: return "pvr";
        default: return "default";
    }
}

bool HasTextureFiles(
    const char* name,
    TextureDatabaseFormat format)
{
    if (!g_pszStorage || !g_pszStorage[0] ||
        !name || !name[0])
        return false;

    if (format != DF_DXT &&
        format != DF_ETC &&
        format != DF_PVR)
        return false;

    std::string path = g_pszStorage;

    if (path.back() != '/')
        path += "/";

    path += "texdb/";
    path += name;
    path += "/";
    path += name;
    path += ".";
    path += FormatName(format);

    return FileExists(path + ".dat") &&
           FileExists(path + ".tmb") &&
           FileExists(path + ".toc");
}

bool SupportsFormat(
    TextureDatabaseFormat format,
    const char* extensions)
{
    if (!extensions)
        return false;

    switch (format)
    {
        case DF_DXT:
            return HasExtension(
                extensions,
                "GL_EXT_texture_compression_s3tc")
                ||
                (
                    HasExtension(
                        extensions,
                        "GL_EXT_texture_compression_dxt1")
                    &&
                    HasExtension(
                        extensions,
                        "GL_ANGLE_texture_compression_dxt3")
                    &&
                    HasExtension(
                        extensions,
                        "GL_ANGLE_texture_compression_dxt5")
                );

        case DF_ETC:
            return HasExtension(
                extensions,
                "GL_OES_compressed_ETC1_RGB8_texture");

        case DF_PVR:
            return HasExtension(
                extensions,
                "GL_IMG_texture_compression_pvrtc");

        default:
            return false;
    }
}

TextureDatabaseFormat SelectFormat(
    const char* name,
    TextureDatabaseFormat requested)
{
    if (requested != DF_Default &&
        requested != DF_DXT &&
        requested != DF_ETC &&
        requested != DF_PVR)
    {
        return requested;
    }

    const char* extensions =
        reinterpret_cast<const char*>(
            glGetString(GL_EXTENSIONS));

    if (!extensions)
    {
        FLog("Monarca: GL context unavailable");
        FLog("Monarca: Selecting installed textures");

        if (requested != DF_Default &&
            HasTextureFiles(name, requested))
        {
            FLog(
                "Monarca: Selected %s for %s",
                FormatName(requested),
                name
            );

            return requested;
        }

        const TextureDatabaseFormat formats[] = {
            DF_DXT,
            DF_ETC,
            DF_PVR
        };

        for (auto format : formats)
        {
            if (HasTextureFiles(name, format))
            {
                FLog(
                    "Monarca: Selected %s for %s",
                    FormatName(format),
                    name
                );

                return format;
            }
        }

        FLog(
            "Monarca ERROR: Missing textures for %s",
            name
        );

        return requested;
    }

    if (requested != DF_Default &&
        HasTextureFiles(name, requested) &&
        SupportsFormat(requested, extensions))
    {
        return requested;
    }

    const TextureDatabaseFormat formats[] = {
        DF_ETC,
        DF_DXT,
        DF_PVR
    };

    for (auto format : formats)
    {
        bool installed =
            HasTextureFiles(name, format);

        bool supported =
            SupportsFormat(format, extensions);

        FLog(
            "Monarca: Texture %s | %s | files=%d GPU=%d",
            name,
            FormatName(format),
            installed,
            supported
        );

        if (installed && supported)
            return format;
    }

    FLog(
        "Monarca ERROR: No compatible textures for %s",
        name
    );

    return requested;
}

}

TextureDatabaseRuntime*
TextureDatabaseRuntime::Load(
    const char* withName,
    bool fullyLoad,
    TextureDatabaseFormat forcedFormat)
{
    if (!withName)
        return nullptr;

    TextureDatabaseFormat selected =
        SelectFormat(withName, forcedFormat);

    FLog(
        "Monarca: Loading texture %s (%s)",
        withName,
        FormatName(selected)
    );

    auto* database = CHook::CallFunction<
        TextureDatabaseRuntime*>(
        g_libGTASA +
        (VER_x32 ? 0x001EA864 + 1 : 0x28771C),
        withName,
        fullyLoad,
        selected
    );

    FLog(
        "Monarca: Texture %s load result: %s",
        withName,
        database ? "OK" : "FAILED"
    );

    return database;
}

void TextureDatabaseRuntime::Register(
    TextureDatabaseRuntime* toRegister)
{
    if (!toRegister)
        return;

    CHook::CallFunction<void>(
        g_libGTASA +
        (VER_x32 ? 0x1E9B48 + 1 : 0x2865D8),
        toRegister
    );
}

void TextureDatabaseRuntime::Unregister(
    TextureDatabaseRuntime* toUnregister)
{
    if (!toUnregister)
        return;

    CHook::CallFunction<void>(
        g_libGTASA +
        (VER_x32 ? 0x1E9C00 + 1 : 0x2866A4),
        toUnregister
    );
}

RwTexture* TextureDatabaseRuntime::GetTexture(
    const char* name)
{
    if (!name)
        return nullptr;

    return ((RwTexture*(*)(const char*))(
        g_libGTASA +
        (VER_x32 ? 0x001E9C64 + 1 : 0x286718)
    ))(name);
}

void TextureDatabaseRuntime::UpdateStreaming(
    float deltaTime,
    bool flush)
{
    CHook::CallFunction<void>(
        g_libGTASA +
        (VER_x32 ? 0x1E9518 + 1 : 0x285DBC),
        deltaTime,
        flush
    );
}

TextureDatabaseRuntime*
TextureDatabaseRuntime::GetDatabase(
    const char* dbName)
{
    if (!dbName)
        return nullptr;

    return CHook::CallFunction<
        TextureDatabaseRuntime*>(
        g_libGTASA +
        (VER_x32 ? 0x1EAC0C + 1 : 0x287AF4),
        dbName
    );
}

void TextureDatabaseRuntime::InjectHooks()
{
}

RwBool TextureAnnihilate(RwTexture* texture)
{
    return CHook::CallFunction<RwBool>(
        g_libGTASA +
        (VER_x32 ? 0x1DB33C + 1 : 0x273A1C),
        texture
    );
}
