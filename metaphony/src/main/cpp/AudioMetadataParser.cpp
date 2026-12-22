#include <jni.h>
#include <string>
#include "android/log_macros.h"
#include "tfile.h"
#include "tfilestream.h"
#include "tpropertymap.h"
#include "fileref.h"
#include "TagLibHelper.h"

jclass audioMetadataParserClass = nullptr;
jmethodID audioMetadataParserPutTagMethodId = nullptr;
jmethodID audioMetadataParserPutPictureMethodId = nullptr;
jmethodID audioMetadataParserPutAudioPropertyMethodId = nullptr;

extern "C" {
JNIEXPORT jint
JNI_OnLoad(JavaVM *vm, void *) {
    JNIEnv *env;
    if (vm->GetEnv(reinterpret_cast<void **>(&env), JNI_VERSION_1_6) != JNI_OK) {
        return JNI_ERR;
    }
    const auto _audioMetadataParserClass = env->FindClass(
            "com/junior0310/metaphony/AudioMetadataParser");
    audioMetadataParserClass = reinterpret_cast<jclass>(env->NewGlobalRef(
            _audioMetadataParserClass));
    audioMetadataParserPutTagMethodId = env->GetMethodID(
            audioMetadataParserClass,
            "putTag", "(Ljava/lang/String;Ljava/lang/String;)V");
    audioMetadataParserPutPictureMethodId = env->GetMethodID(
            audioMetadataParserClass,
            "putPicture", "(Ljava/lang/String;Ljava/lang/String;[B)V");
    audioMetadataParserPutAudioPropertyMethodId = env->GetMethodID(
            audioMetadataParserClass,
            "putAudioProperty", "(Ljava/lang/String;I)V");
    env->DeleteLocalRef(_audioMetadataParserClass);
    return JNI_VERSION_1_6;
}

JNIEXPORT void
JNI_OnUnload(JavaVM *vm, void *) {
    JNIEnv *env;
    if (vm->GetEnv(reinterpret_cast<void **>(&env), JNI_VERSION_1_6) != JNI_OK) {
        return;
    }
    env->DeleteGlobalRef(audioMetadataParserClass);
    audioMetadataParserClass = nullptr;
    audioMetadataParserPutTagMethodId = nullptr;
    audioMetadataParserPutPictureMethodId = nullptr;
    audioMetadataParserPutAudioPropertyMethodId = nullptr;
}

JNIEXPORT jboolean JNICALL
Java_com_junior0310_metaphony_AudioMetadataParser_readMetadata(
        JNIEnv *env,
        jobject thiz,
        jstring filename,
        jint fd) {
    const auto stream = std::make_unique<TagLib::FileStream>(fd, true);
    const auto rawFile = TagLibHelper::detectParser(
            env->GetStringUTFChars(filename, nullptr),
            stream.get(),
            true,
            TagLib::AudioProperties::ReadStyle::Accurate);
    if (!rawFile) {
        return static_cast<jboolean>(false);
    }
    const std::unique_ptr<TagLib::File> file(rawFile);
    if (file->tag()) {
        const auto tags = file->properties();
        if (!tags.isEmpty()) {
            for (const auto &[key, values]: tags) {
                const auto jKey = env->NewStringUTF(key.toCString(true));
                for (const auto &value: values) {
                    const auto jValue = env->NewStringUTF(value.toCString(true));
                    env->CallVoidMethod(
                            thiz,
                            audioMetadataParserPutTagMethodId,
                            jKey,
                            jValue);
                }
            }
        }
        const auto picture = file->complexProperties("PICTURE");
        for (const auto &x: picture) {
            const auto pictureType = x["pictureType"].toString();
            const auto mimeType = x["mimeType"].toString();
            const auto data = x["data"].toByteVector();
            const auto jPictureType = env->NewStringUTF(pictureType.toCString(true));
            const auto jMimeType = env->NewStringUTF(mimeType.toCString(true));
            const auto jDataSize = static_cast<jint>(data.size());
            const auto jData = env->NewByteArray(jDataSize);
            env->SetByteArrayRegion(
                    jData,
                    0,
                    jDataSize,
                    reinterpret_cast<const jbyte *>(data.data()));
            env->CallVoidMethod(
                    thiz,
                    audioMetadataParserPutPictureMethodId,
                    jPictureType,
                    jMimeType,
                    jData);
        }
    }
    const auto audioProperties = file->audioProperties();
    if (audioProperties) {
        env->CallVoidMethod(
                thiz,
                audioMetadataParserPutAudioPropertyMethodId,
                env->NewStringUTF("BITRATE"),
                static_cast<jint>(audioProperties->bitrate()));
        env->CallVoidMethod(
                thiz,
                audioMetadataParserPutAudioPropertyMethodId,
                env->NewStringUTF("LENGTH_SECONDS"),
                static_cast<jint>(audioProperties->lengthInSeconds()));
        env->CallVoidMethod(
                thiz,
                audioMetadataParserPutAudioPropertyMethodId,
                env->NewStringUTF("SAMPLE_RATE"),
                static_cast<jint>(audioProperties->sampleRate()));
        env->CallVoidMethod(
                thiz,
                audioMetadataParserPutAudioPropertyMethodId,
                env->NewStringUTF("CHANNELS"),
                static_cast<jint>(audioProperties->channels()));
    }
    return static_cast<jboolean>(true);
}
}
// BigCar: writes title / artist / cover into a downloaded file (a plain path in the app's cache
// dir), so the library shows a YouTube / SoundCloud download like any tagged song. TagLib picks the
// format (MP4 ilst, ID3v2...); the cover goes through the generic "PICTURE" complex property.
extern "C" JNIEXPORT jboolean JNICALL
Java_com_junior0310_metaphony_AudioMetadataParser_writeMetadata(
        JNIEnv *env,
        jobject,
        jstring path,
        jstring title,
        jstring artist,
        jstring mimeType,
        jbyteArray picture) {
    const char *cPath = env->GetStringUTFChars(path, nullptr);
    TagLib::FileRef ref(cPath);
    env->ReleaseStringUTFChars(path, cPath);
    if (ref.isNull()) {
        return static_cast<jboolean>(false);
    }
    auto properties = ref.properties();
    const auto put = [&](const char *key, jstring value) {
        if (value == nullptr) return;
        const char *cValue = env->GetStringUTFChars(value, nullptr);
        properties.replace(key, TagLib::StringList(TagLib::String(cValue, TagLib::String::UTF8)));
        env->ReleaseStringUTFChars(value, cValue);
    };
    put("TITLE", title);
    put("ARTIST", artist);
    ref.setProperties(properties);
    if (picture != nullptr && mimeType != nullptr) {
        const auto size = env->GetArrayLength(picture);
        TagLib::ByteVector data(static_cast<unsigned int>(size), 0);
        env->GetByteArrayRegion(picture, 0, size, reinterpret_cast<jbyte *>(data.data()));
        const char *cMime = env->GetStringUTFChars(mimeType, nullptr);
        TagLib::VariantMap cover;
        cover["data"] = data;
        cover["mimeType"] = TagLib::String(cMime);
        cover["pictureType"] = TagLib::String("Front Cover");
        cover["description"] = TagLib::String("");
        env->ReleaseStringUTFChars(mimeType, cMime);
        TagLib::List<TagLib::VariantMap> pictures;
        pictures.append(cover);
        ref.setComplexProperties("PICTURE", pictures);
    }
    return static_cast<jboolean>(ref.save());
}
