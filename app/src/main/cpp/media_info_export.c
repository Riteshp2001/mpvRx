/* SPDX-License-Identifier: AGPL-3.0-or-later */
// Reuse the FFmpeg already packaged by mpvlib, including FongMi's combined library.
// Only public FFmpeg APIs/headers are used. Never run an external executable.
#include <jni.h>
#include <dlfcn.h>
#include <errno.h>
#include <stdint.h>
#include <inttypes.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>
#include <libavformat/avformat.h>
#include <libswresample/swresample.h>
#include <libavcodec/avcodec.h>
#include <libavutil/avutil.h>
#include <libavutil/mem.h>
#include <libavutil/dict.h>

#define EXPORT_MAX_STREAMS 256
#define EXPORT_MAX_ATTACHMENT (64 * 1024 * 1024)
#define NAME_LIMIT 512
#define DESCRIPTOR_LIMIT (2 * NAME_LIMIT + 128)
#define FF_API(X) \
    X(avformat_version) X(avcodec_version) X(avutil_version) \
    X(avformat_alloc_context) X(avformat_open_input) X(avformat_find_stream_info) \
    X(avformat_close_input) X(avformat_free_context) X(avformat_alloc_output_context2) \
    X(avformat_new_stream) X(av_read_frame) X(avformat_write_header) \
    X(av_interleaved_write_frame) X(av_write_trailer) X(av_guess_format) X(avformat_query_codec) \
    X(avio_alloc_context) X(avio_context_free) X(avio_open2) X(avio_closep) \
    X(av_malloc) X(av_free) X(av_dict_get) X(av_dict_set) X(av_dict_free) X(av_dict_copy) \
    X(avcodec_parameters_copy) X(av_packet_alloc) X(av_packet_free) X(av_packet_unref) \
    X(av_packet_rescale_ts) X(av_packet_get_side_data)

typedef struct {
    void *libs[3];
#define DECLARE(name) __typeof__(&name) name;
    FF_API(DECLARE)
#undef DECLARE
} Ffmpeg;

static void close_api(Ffmpeg *api) {
    for (int i = 2; i >= 0; --i) if (api->libs[i]) dlclose(api->libs[i]);
}

static void *find_symbol(Ffmpeg *api, const char *name) {
    for (int i = 0; i < 3; ++i) {
        if (!api->libs[i]) continue;
        void *symbol = dlsym(api->libs[i], name);
        if (symbol) return symbol;
    }
    return NULL;
}

static int open_api(Ffmpeg *api) {
    memset(api, 0, sizeof(*api));
    api->libs[0] = dlopen("libffmpeg.so", RTLD_NOW | RTLD_LOCAL);
    if (!api->libs[0]) {
        api->libs[0] = dlopen("libavformat.so", RTLD_NOW | RTLD_LOCAL);
        api->libs[1] = dlopen("libavcodec.so", RTLD_NOW | RTLD_LOCAL);
        api->libs[2] = dlopen("libavutil.so", RTLD_NOW | RTLD_LOCAL);
        if (!api->libs[0] || !api->libs[1] || !api->libs[2]) return AVERROR(ENOSYS);
    }
#define LOAD(name) do { api->name = (__typeof__(api->name))find_symbol(api, #name); if (!api->name) return AVERROR(ENOSYS); } while (0);
    FF_API(LOAD)
#undef LOAD
    // Public structure layout is supported only at a compatible library ABI and newer/equal API.
    if ((api->avformat_version() >> 16) != LIBAVFORMAT_VERSION_MAJOR ||
        (api->avcodec_version() >> 16) != LIBAVCODEC_VERSION_MAJOR ||
        (api->avutil_version() >> 16) != LIBAVUTIL_VERSION_MAJOR ||
        api->avformat_version() < LIBAVFORMAT_VERSION_INT ||
        api->avcodec_version() < LIBAVCODEC_VERSION_INT ||
        api->avutil_version() < LIBAVUTIL_VERSION_INT) return AVERROR(ENOSYS);
    return 0;
}

typedef struct {
    JNIEnv *env;
    jobject thread;
    jmethodID is_interrupted;
    int fd;
    int64_t size;
    int64_t pos;
} ExportInput;

static int cancelled(void *opaque) {
    ExportInput *input = opaque;
    if (!input->thread || !input->is_interrupted) return 0;
    return (*input->env)->CallBooleanMethod(input->env, input->thread, input->is_interrupted) == JNI_TRUE;
}

static int prepare_input(JNIEnv *env, int fd, ExportInput *input) {
    memset(input, 0, sizeof(*input));
    input->env = env;
    input->fd = fd;
    off_t end = lseek(fd, 0, SEEK_END);
    if (end <= 0) return AVERROR(EINVAL); // Never pull a non-seekable/network stream into cache.
    input->size = end;
    jclass thread_class = (*env)->FindClass(env, "java/lang/Thread");
    if (!thread_class) return AVERROR(EINVAL);
    jmethodID current = (*env)->GetStaticMethodID(env, thread_class, "currentThread", "()Ljava/lang/Thread;");
    input->is_interrupted = (*env)->GetMethodID(env, thread_class, "isInterrupted", "()Z");
    if (!current || !input->is_interrupted) { (*env)->DeleteLocalRef(env, thread_class); return AVERROR(EINVAL); }
    input->thread = (*env)->CallStaticObjectMethod(env, thread_class, current);
    (*env)->DeleteLocalRef(env, thread_class);
    return input->thread ? 0 : AVERROR(EINVAL);
}

static int read_input(void *opaque, uint8_t *buffer, int size) {
    ExportInput *input = opaque;
    if (cancelled(input)) return AVERROR_EXIT;
    if (input->pos >= input->size) return AVERROR_EOF;
    if (size > input->size - input->pos) size = (int)(input->size - input->pos);
    ssize_t ret;
    do { ret = pread(input->fd, buffer, size, (off_t)input->pos); } while (ret < 0 && errno == EINTR && !cancelled(input));
    if (ret < 0) return AVERROR(errno);
    if (!ret) return AVERROR_EOF;
    input->pos += ret;
    return (int)ret;
}

static int64_t seek_input(void *opaque, int64_t offset, int whence) {
    ExportInput *input = opaque;
    if (cancelled(input)) return AVERROR_EXIT;
    whence &= ~AVSEEK_FORCE;
    if (whence == AVSEEK_SIZE) return input->size;
    int64_t base;
    switch (whence) {
        case SEEK_SET: base = 0; break;
        case SEEK_CUR: base = input->pos; break;
        case SEEK_END: base = input->size; break;
        default: return AVERROR(EINVAL);
    }
    if (offset < -base || offset > input->size - base) return AVERROR(EINVAL);
    return input->pos = base + offset;
}

// A local, explicitly selected file is the only authorized input. Block any demuxer request
// for an additional path/URL (playlist, external reference, etc.).
static int prohibit_nested_io(AVFormatContext *ctx, AVIOContext **pb, const char *url, int flags, AVDictionary **options) {
    (void)ctx; (void)pb; (void)url; (void)flags; (void)options;
    return AVERROR(EPERM);
}

static int open_input(Ffmpeg *api, ExportInput *input, AVFormatContext **ctx, AVIOContext **io) {
    uint8_t *buffer = api->av_malloc(64 * 1024);
    if (!buffer) return AVERROR(ENOMEM);
    *io = api->avio_alloc_context(buffer, 64 * 1024, 0, input, read_input, NULL, seek_input);
    if (!*io) { api->av_free(buffer); return AVERROR(ENOMEM); }
    *ctx = api->avformat_alloc_context();
    if (!*ctx) return AVERROR(ENOMEM);
    (*ctx)->pb = *io;
    (*ctx)->flags |= AVFMT_FLAG_CUSTOM_IO;
    (*ctx)->io_open = prohibit_nested_io;
    (*ctx)->interrupt_callback = (AVIOInterruptCB){cancelled, input};
    (*ctx)->max_streams = EXPORT_MAX_STREAMS;
    (*ctx)->probesize = 4 * 1024 * 1024;
    (*ctx)->max_analyze_duration = 2 * AV_TIME_BASE;
    AVDictionary *options = NULL;
    api->av_dict_set(&options, "format_whitelist", "matroska,webm,mov,mp4,m4a,3gp,3g2,mj2,mpegts,mpeg,avi,asf,ogg", 0);
    int result = api->avformat_open_input(ctx, NULL, NULL, &options);
    api->av_dict_free(&options);
    if (result < 0) return result;
    // MKV/MOV have track metadata in their headers; do not run decoders/scan video for ordinary exports.
    if (!(*ctx)->nb_streams || strstr((*ctx)->iformat->name, "mpegts"))
        result = api->avformat_find_stream_info(*ctx, NULL);
    return result;
}

static void close_input(Ffmpeg *api, AVFormatContext **ctx, AVIOContext **io, ExportInput *input) {
    if (*ctx) api->avformat_close_input(ctx);
    if (*io) {
        api->av_free((*io)->buffer);
        (*io)->buffer = NULL;
        api->avio_context_free(io);
    }
    if (input->thread) (*input->env)->DeleteLocalRef(input->env, input->thread);
}

static const char *metadata(Ffmpeg *api, AVStream *stream, const char *key) {
    const AVDictionaryEntry *entry = api->av_dict_get(stream->metadata, key, NULL, 0);
    return entry ? entry->value : "";
}

static const char *subtitle_muxer(Ffmpeg *api, enum AVCodecID codec, const char **extension) {
    const char *muxer = NULL;
    *extension = "";
    switch (codec) {
        case AV_CODEC_ID_TEXT: case AV_CODEC_ID_SUBRIP: *extension = "srt"; return "raw-srt";
        case AV_CODEC_ID_ASS: case AV_CODEC_ID_SSA: *extension = "ass"; return "raw-ass";
        case AV_CODEC_ID_WEBVTT: *extension = "vtt"; return "raw-vtt";
        case AV_CODEC_ID_HDMV_PGS_SUBTITLE: *extension = "sup"; return "raw-sup";
        case AV_CODEC_ID_MOV_TEXT: muxer = "mp4"; *extension = "mp4"; break;
        default: break;
    }
    // VobSub, DVB, and other compatible formats can be preserved losslessly in a
    // subtitle-only Matroska file rather than inventing a broken standalone text file.
    const AVOutputFormat *format = muxer ? api->av_guess_format(muxer, NULL, NULL) : NULL;
    if (format && api->avformat_query_codec(format, codec, FF_COMPLIANCE_NORMAL) > 0) return muxer;
    if (codec == AV_CODEC_ID_MOV_TEXT) {
        // mpvlib enables the QuickTime muxer, but not necessarily its distinct MP4 muxer.
        format = api->av_guess_format("mov", NULL, NULL);
        if (format && api->avformat_query_codec(format, codec, FF_COMPLIANCE_NORMAL) > 0) {
            *extension = "mov";
            return "mov";
        }
    }
    format = api->av_guess_format("matroska", NULL, NULL);
    if (format && api->avformat_query_codec(format, codec, FF_COMPLIANCE_NORMAL) > 0) {
        *extension = "mks";
        return "matroska";
    }
    *extension = "";
    return NULL;
}

static const char *attachment_extension(const uint8_t *data, int n) {
    if (!data || n < 4 || n > EXPORT_MAX_ATTACHMENT) return NULL;
    if (!memcmp(data, "\x00\x01\x00\x00", 4) || !memcmp(data, "true", 4)) return "ttf";
    if (!memcmp(data, "OTTO", 4)) return "otf";
    if (!memcmp(data, "ttcf", 4)) return "ttc";
    if (!memcmp(data, "wOFF", 4)) return "woff";
    if (!memcmp(data, "wOF2", 4)) return "woff2";
    if (n >= 8 && !memcmp(data, "\x89PNG\r\n\x1a\n", 8)) return "png";
    if (data[0] == 0xff && data[1] == 0xd8 && data[2] == 0xff) return "jpg";
    if (n >= 6 && (!memcmp(data, "GIF87a", 6) || !memcmp(data, "GIF89a", 6))) return "gif";
    if (n >= 12 && !memcmp(data, "RIFF", 4) && !memcmp(data + 8, "WEBP", 4)) return "webp";
    if (data[0] == 'B' && data[1] == 'M') return "bmp";
    return NULL; // No scripts, config files, executable attachments, or arbitrary extensions.
}

typedef struct {
    char kind;
    int ordinal;
    const char *extension;
    const char *muxer;
    const char *name;
    const uint8_t *bytes;
    int size;
} ExportDescriptor;

static ExportDescriptor describe(Ffmpeg *api, AVStream *stream, int ordinal) {
    ExportDescriptor d = {0};
    if (stream->codecpar->codec_type == AVMEDIA_TYPE_SUBTITLE) {
        d.kind = 's';
        d.ordinal = ordinal;
        d.muxer = subtitle_muxer(api, stream->codecpar->codec_id, &d.extension);
        d.name = metadata(api, stream, "language");
    } else if (stream->codecpar->codec_type == AVMEDIA_TYPE_ATTACHMENT || stream->disposition & AV_DISPOSITION_ATTACHED_PIC) {
        if (stream->disposition & AV_DISPOSITION_ATTACHED_PIC) {
            d.bytes = stream->attached_pic.data;
            d.size = stream->attached_pic.size;
        } else {
            d.bytes = stream->codecpar->extradata;
            d.size = stream->codecpar->extradata_size;
        }
        d.extension = attachment_extension(d.bytes, d.size);
        if (d.extension) {
            d.kind = 'a';
            d.ordinal = 0;
            d.name = metadata(api, stream, "filename");
        }
    }
    return d;
}

// ASCII only across JNI. Encode arbitrary UTF-8 attachment names as hex (NewStringUTF uses
// modified UTF-8). Recheck the complete descriptor on export to reject stale metadata.
static int describe_string(AVStream *stream, ExportDescriptor d, char *buffer, size_t capacity) {
    if (!d.kind) return 0;
    int prefix = snprintf(buffer, capacity, "%c|%d|%d|%d|%d|%s|", d.kind, stream->index, d.ordinal,
                          stream->id, stream->codecpar->codec_id, d.extension ? d.extension : "");
    if (prefix < 0 || (size_t)prefix >= capacity) return 0;
    static const char hex[] = "0123456789abcdef";
    size_t count = d.name ? strnlen(d.name, NAME_LIMIT) : 0;
    if ((size_t)prefix + count * 2 >= capacity) return 0;
    for (size_t i = 0; i < count; ++i) {
        unsigned char c = (unsigned char)d.name[i];
        buffer[prefix + i * 2] = hex[c >> 4];
        buffer[prefix + i * 2 + 1] = hex[c & 15];
    }
    buffer[prefix + count * 2] = '\0';
    return 1;
}

static int write_attachment(ExportInput *input, ExportDescriptor d, const char *path) {
    FILE *file = fopen(path, "wb");
    if (!file) return AVERROR(errno);
    int pos = 0, result = 0;
    while (pos < d.size) {
        if (cancelled(input)) { result = AVERROR_EXIT; break; }
        size_t chunk = (size_t)(d.size - pos < 65536 ? d.size - pos : 65536);
        if (fwrite(d.bytes + pos, 1, chunk, file) != chunk) { result = AVERROR(EIO); break; }
        pos += (int)chunk;
    }
    if (fclose(file) && result >= 0) result = AVERROR(EIO);
    return result;
}

// The mpvlib build intentionally disables the standalone subtitle muxers. Write the
// standard lossless subtitle file framing around FFmpeg-demuxed (already decompressed)
// packets, preserving timings, ASS styles/read order, and PGS segment data.
static int write_bytes(FILE *file, const void *data, size_t size) {
    return size == 0 || fwrite(data, 1, size, file) == size ? 0 : AVERROR(EIO);
}

static void be32(uint8_t *out, uint32_t value) {
    out[0] = value >> 24; out[1] = value >> 16; out[2] = value >> 8; out[3] = value;
}

static int write_sup_packet(FILE *file, const AVPacket *packet) {
    uint8_t header[10] = {'P', 'G'};
    be32(header + 2, packet->pts == AV_NOPTS_VALUE ? 0 : (uint32_t)packet->pts);
    be32(header + 6, packet->dts == AV_NOPTS_VALUE ? 0 : (uint32_t)packet->dts);
    const uint8_t *data = packet->data;
    int remaining = packet->size;
    // Every segment has its own SUP timestamp header, including multiple segments in a MKV block.
    while (remaining >= 3) {
        int segment = 3 + ((int)data[1] << 8) + data[2];
        if (segment > remaining) return AVERROR_INVALIDDATA;
        if (write_bytes(file, header, sizeof(header)) < 0 || write_bytes(file, data, (size_t)segment) < 0) return AVERROR(EIO);
        data += segment;
        remaining -= segment;
    }
    return remaining ? AVERROR_INVALIDDATA : 0;
}

static void cue_time(char *out, size_t size, int64_t value, int ass, int vtt) {
    if (value < 0) value = 0;
    int64_t base = ass ? 100 : 1000;
    int64_t sec = value / base;
    int frac = (int)(value % base);
    if (ass) snprintf(out, size, "%" PRId64 ":%02d:%02d.%02d", sec / 3600, (int)(sec / 60 % 60), (int)(sec % 60), frac);
    else snprintf(out, size, "%02" PRId64 ":%02d:%02d%c%03d", sec / 3600, (int)(sec / 60 % 60), (int)(sec % 60), vtt ? '.' : ',', frac);
}

static int cue_bounds(const AVPacket *packet, int64_t *start, int64_t *end) {
    if (packet->pts == AV_NOPTS_VALUE || packet->duration < 0 || packet->pts > INT64_MAX - packet->duration)
        return AVERROR_INVALIDDATA;
    *start = packet->pts;
    *end = packet->pts + packet->duration;
    return 0;
}

static int write_text_packet(Ffmpeg *api, FILE *file, const AVPacket *packet, int index, int vtt) {
    int64_t start, end;
    if (cue_bounds(packet, &start, &end) < 0) return AVERROR_INVALIDDATA;
    char begin[64], finish[64];
    cue_time(begin, sizeof(begin), start, 0, vtt);
    cue_time(finish, sizeof(finish), end, 0, vtt);
    if (!vtt && fprintf(file, "%d\n", index) < 0) return AVERROR(EIO);
    if (vtt) {
        size_t n = 0;
        const uint8_t *data = api->av_packet_get_side_data(packet, AV_PKT_DATA_WEBVTT_IDENTIFIER, &n);
        if (data && n && (write_bytes(file, data, n) < 0 || fputc('\n', file) == EOF)) return AVERROR(EIO);
    }
    if (fprintf(file, "%s --> %s", begin, finish) < 0) return AVERROR(EIO);
    if (vtt) {
        size_t n = 0;
        const uint8_t *data = api->av_packet_get_side_data(packet, AV_PKT_DATA_WEBVTT_SETTINGS, &n);
        if (data && n && (fputc(' ', file) == EOF || write_bytes(file, data, n) < 0)) return AVERROR(EIO);
    }
    // Preserve the demuxed subtitle payload as-is, including multiline cues.
    if (fputc('\n', file) == EOF || write_bytes(file, packet->data, packet->size) < 0 || fputs("\n\n", file) == EOF) return AVERROR(EIO);
    return 0;
}

typedef struct { int64_t order; int sequence; char *line; size_t size; } AssCue;
typedef struct { AssCue *cues; size_t count; size_t capacity; size_t bytes; int ssa; char *header; size_t header_size; size_t prefix_size; } AssWriter;

static int prepare_ass(AssWriter *writer, AVCodecParameters *parameters, FILE *file) {
    int n = parameters->extradata_size;
    if (!parameters->extradata || n <= 0 || n > EXPORT_MAX_ATTACHMENT) return AVERROR_INVALIDDATA;
    writer->header = malloc((size_t)n + 1);
    if (!writer->header) return AVERROR(ENOMEM);
    memcpy(writer->header, parameters->extradata, n);
    writer->header[n] = '\0';
    writer->header_size = strnlen(writer->header, (size_t)n);
    writer->ssa = strstr(writer->header, "[V4+ Styles]") == NULL;
    char *events = strstr(writer->header, "[Events]");
    char *format = events ? strstr(events, "Format:") : NULL;
    char *format_end = format ? strchr(format, '\n') : NULL;
    writer->prefix_size = format_end ? (size_t)(format_end + 1 - writer->header) : writer->header_size;
    if (write_bytes(file, writer->header, writer->prefix_size) < 0) return AVERROR(EIO);
    if (writer->prefix_size && writer->header[writer->prefix_size - 1] != '\n' && fputc('\n', file) == EOF) return AVERROR(EIO);
    if (!events && fputs("\n[Events]\n", file) == EOF) return AVERROR(EIO);
    if (!format && fprintf(file, "Format: %s, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text\n", writer->ssa ? "Marked" : "Layer") < 0) return AVERROR(EIO);
    return 0;
}

static int add_ass_cue(AssWriter *writer, const AVPacket *packet) {
    int64_t start, end;
    if (cue_bounds(packet, &start, &end) < 0 || packet->size < 5 || packet->size > EXPORT_MAX_ATTACHMENT) return AVERROR_INVALIDDATA;
    const char *data = (const char *)packet->data;
    const char *comma1 = memchr(data, ',', (size_t)packet->size);
    const char *comma2 = comma1 ? memchr(comma1 + 1, ',', (size_t)(data + packet->size - comma1 - 1)) : NULL;
    if (!comma1 || !comma2 || comma1 - data > 20 || comma2 - comma1 > 32) return AVERROR_INVALIDDATA;
    char read_order[24];
    size_t order_length = (size_t)(comma1 - data);
    memcpy(read_order, data, order_length);
    read_order[order_length] = '\0';
    char *end_order = NULL;
    errno = 0;
    int64_t order = strtoll(read_order, &end_order, 10);
    if (errno || !end_order || *end_order || end_order == read_order) return AVERROR_INVALIDDATA;
    const char *layer = comma1 + 1;
    size_t layer_size = (size_t)(comma2 - layer);
    // SSA inserts its historical Marked= prefix, when not already present.
    const char *marked = writer->ssa && (layer_size < 7 || memcmp(layer, "Marked=", 7)) ? "Marked=" : "";
    char begin[64], finish[64], prefix[200];
    cue_time(begin, sizeof(begin), start, 1, 0);
    cue_time(finish, sizeof(finish), end, 1, 0);
    int prefix_size = snprintf(prefix, sizeof(prefix), "Dialogue: %s%.*s,%s,%s,", marked, (int)layer_size, layer, begin, finish);
    if (prefix_size < 0 || (size_t)prefix_size >= sizeof(prefix)) return AVERROR_INVALIDDATA;
    const char *body = comma2 + 1;
    size_t body_size = (size_t)(data + packet->size - body);
    while (body_size && (body[body_size - 1] == '\r' || body[body_size - 1] == '\n' || body[body_size - 1] == '\0')) --body_size;
    size_t size = (size_t)prefix_size + body_size + 1;
    if (writer->count >= 1000000 || writer->bytes > EXPORT_MAX_ATTACHMENT || size > EXPORT_MAX_ATTACHMENT - writer->bytes) return AVERROR(ENOMEM);
    if (writer->count == writer->capacity) {
        size_t capacity = writer->capacity ? writer->capacity * 2 : 256;
        AssCue *next = realloc(writer->cues, capacity * sizeof(*next));
        if (!next) return AVERROR(ENOMEM);
        writer->cues = next;
        writer->capacity = capacity;
    }
    char *line = malloc(size);
    if (!line) return AVERROR(ENOMEM);
    memcpy(line, prefix, (size_t)prefix_size);
    memcpy(line + prefix_size, body, body_size);
    line[size - 1] = '\n';
    writer->cues[writer->count] = (AssCue){order, (int)writer->count, line, size};
    writer->count++;
    writer->bytes += size;
    return 0;
}

static int compare_cues(const void *lhs, const void *rhs) {
    const AssCue *a = lhs, *b = rhs;
    if (a->order != b->order) return a->order < b->order ? -1 : 1;
    return a->sequence < b->sequence ? -1 : a->sequence != b->sequence;
}

static int finish_ass(AssWriter *writer, ExportInput *input, FILE *file) {
    qsort(writer->cues, writer->count, sizeof(*writer->cues), compare_cues);
    for (size_t i = 0; i < writer->count; ++i) {
        if (cancelled(input)) return AVERROR_EXIT;
        if (write_bytes(file, writer->cues[i].line, writer->cues[i].size) < 0) return AVERROR(EIO);
    }
    return write_bytes(file, writer->header + writer->prefix_size, writer->header_size - writer->prefix_size);
}

static void free_ass(AssWriter *writer) {
    for (size_t i = 0; i < writer->count; ++i) free(writer->cues[i].line);
    free(writer->cues);
    free(writer->header);
}

static int write_raw_subtitle(Ffmpeg *api, ExportInput *input, AVFormatContext *in, AVStream *source, ExportDescriptor d, const char *path) {
    FILE *file = fopen(path, "wb");
    if (!file) return AVERROR(errno);
    int sup = !strcmp(d.muxer, "raw-sup"), ass = !strcmp(d.muxer, "raw-ass"), vtt = !strcmp(d.muxer, "raw-vtt");
    AssWriter writer = {0};
    int result = ass ? prepare_ass(&writer, source->codecpar, file) : 0;
    if (vtt && fputs("WEBVTT\n\n", file) == EOF) result = AVERROR(EIO);
    AVPacket *packet = api->av_packet_alloc();
    if (!packet && result >= 0) result = AVERROR(ENOMEM);
    int count = 0;
    while (result >= 0 && !cancelled(input) && (result = api->av_read_frame(in, packet)) >= 0) {
        if (packet->stream_index == source->index && packet->size > 0) {
            api->av_packet_rescale_ts(packet, source->time_base, (AVRational){1, sup ? 90000 : ass ? 100 : 1000});
            result = sup ? write_sup_packet(file, packet) : ass ? add_ass_cue(&writer, packet) : write_text_packet(api, file, packet, count + 1, vtt);
            if (result >= 0) ++count;
        }
        api->av_packet_unref(packet);
    }
    if (cancelled(input)) result = AVERROR_EXIT;
    else if (result == AVERROR_EOF && count > 0) result = ass ? finish_ass(&writer, input, file) : 0;
    else if (result == AVERROR_EOF) result = AVERROR(ENODATA);
    if (packet) api->av_packet_free(&packet);
    free_ass(&writer);
    if (fclose(file) && result >= 0) result = AVERROR(EIO);
    return result;
}

static int write_subtitle(Ffmpeg *api, ExportInput *input, AVFormatContext *in, AVStream *source, ExportDescriptor d, const char *path) {
    AVFormatContext *out = NULL;
    AVPacket *packet = NULL;
    int result = api->avformat_alloc_output_context2(&out, NULL, d.muxer, path);
    if (result < 0 || !out) return result < 0 ? result : AVERROR(ENOMEM);
    AVStream *destination = api->avformat_new_stream(out, NULL);
    if (!destination) { result = AVERROR(ENOMEM); goto done; }
    result = api->avcodec_parameters_copy(destination->codecpar, source->codecpar);
    if (result < 0) goto done;
    destination->codecpar->codec_tag = 0;
    destination->time_base = source->time_base;
    api->av_dict_copy(&destination->metadata, source->metadata, 0);
    out->interrupt_callback = (AVIOInterruptCB){cancelled, input};
    result = api->avio_open2(&out->pb, path, AVIO_FLAG_WRITE, &out->interrupt_callback, NULL);
    if (result < 0) goto done;
    result = api->avformat_write_header(out, NULL);
    if (result < 0) goto done;
    packet = api->av_packet_alloc();
    if (!packet) { result = AVERROR(ENOMEM); goto done; }
    int packets_written = 0;
    while (!cancelled(input) && (result = api->av_read_frame(in, packet)) >= 0) {
        if (packet->stream_index == source->index) {
            api->av_packet_rescale_ts(packet, source->time_base, destination->time_base);
            packet->stream_index = destination->index;
            packet->pos = -1;
            result = api->av_interleaved_write_frame(out, packet);
            if (result < 0) break;
            ++packets_written;
        }
        api->av_packet_unref(packet);
    }
    if (cancelled(input)) result = AVERROR_EXIT;
    else if (result == AVERROR_EOF && packets_written > 0) result = api->av_write_trailer(out);
    else if (result == AVERROR_EOF) result = AVERROR(ENODATA);
done:
    if (packet) api->av_packet_free(&packet);
    if (out->pb) {
        int close_result = api->avio_closep(&out->pb);
        if (result >= 0 && close_result < 0) result = close_result;
    }
    api->avformat_free_context(out);
    return result;
}

JNIEXPORT jobjectArray JNICALL
Java_app_gyrolet_mpvrx_utils_media_MediaInfoOps_nativeListExports(JNIEnv *env, jobject self, jint fd) {
    (void)self;
    Ffmpeg api;
    if (open_api(&api) < 0) { close_api(&api); return NULL; }
    ExportInput input;
    AVFormatContext *ctx = NULL;
    AVIOContext *io = NULL;
    jobjectArray array = NULL;
    if (prepare_input(env, fd, &input) < 0 || open_input(&api, &input, &ctx, &io) < 0) goto done;
    jclass string_class = (*env)->FindClass(env, "java/lang/String");
    if (!string_class) goto done;
    array = (*env)->NewObjectArray(env, (jsize)ctx->nb_streams, string_class, NULL);
    (*env)->DeleteLocalRef(env, string_class);
    if (!array) goto done;
    int ordinal = 0;
    for (unsigned i = 0; i < ctx->nb_streams; ++i) {
        AVStream *stream = ctx->streams[i];
        ExportDescriptor d = describe(&api, stream, ordinal);
        if (stream->codecpar->codec_type == AVMEDIA_TYPE_SUBTITLE) ++ordinal;
        char descriptor[DESCRIPTOR_LIMIT];
        if (!describe_string(stream, d, descriptor, sizeof(descriptor))) continue;
        jstring item = (*env)->NewStringUTF(env, descriptor);
        if (!item) break;
        (*env)->SetObjectArrayElement(env, array, (jsize)i, item);
        (*env)->DeleteLocalRef(env, item);
    }
done:
    close_input(&api, &ctx, &io, &input);
    close_api(&api);
    return array;
}

JNIEXPORT jint JNICALL
Java_app_gyrolet_mpvrx_utils_media_MediaInfoOps_nativeExport(JNIEnv *env, jobject self, jint fd, jint index, jstring expected_descriptor, jstring output_path) {
    (void)self;
    Ffmpeg api;
    int result = open_api(&api);
    if (result < 0) { close_api(&api); return result; }
    ExportInput input;
    AVFormatContext *ctx = NULL;
    AVIOContext *io = NULL;
    const char *expected = NULL, *path = NULL;
    result = prepare_input(env, fd, &input);
    if (result < 0) goto done;
    result = open_input(&api, &input, &ctx, &io);
    if (result < 0) goto done;
    result = AVERROR(EINVAL);
    if (index < 0 || (unsigned)index >= ctx->nb_streams) goto done;
    expected = (*env)->GetStringUTFChars(env, expected_descriptor, NULL);
    path = (*env)->GetStringUTFChars(env, output_path, NULL);
    if (!expected || !path) goto done;
    int ordinal = 0;
    for (int i = 0; i < index; ++i) if (ctx->streams[i]->codecpar->codec_type == AVMEDIA_TYPE_SUBTITLE) ++ordinal;
    AVStream *stream = ctx->streams[index];
    ExportDescriptor d = describe(&api, stream, ordinal);
    char descriptor[DESCRIPTOR_LIMIT];
    if (!describe_string(stream, d, descriptor, sizeof(descriptor)) || strcmp(expected, descriptor) != 0) goto done;
    if (d.kind == 'a') result = write_attachment(&input, d, path);
    else if (d.kind == 's' && d.muxer) {
        // Do not decode or retain packets from video/audio and other subtitle tracks.
        for (unsigned i = 0; i < ctx->nb_streams; ++i) {
            if (i != (unsigned)index) ctx->streams[i]->discard = AVDISCARD_ALL;
        }
        result = !strncmp(d.muxer, "raw-", 4)
            ? write_raw_subtitle(&api, &input, ctx, stream, d, path)
            : write_subtitle(&api, &input, ctx, stream, d, path);
    }
done:
    if (expected) (*env)->ReleaseStringUTFChars(env, expected_descriptor, expected);
    if (path) (*env)->ReleaseStringUTFChars(env, output_path, path);
    close_input(&api, &ctx, &io, &input);
    close_api(&api);
    return result;
}

// Read just the selected audio window. Keep the video timeline, including gaps
// and codec preroll, even when Android does not expose an E-AC-3 decoder.
JNIEXPORT jbyteArray JNICALL
Java_app_gyrolet_mpvrx_repository_ai_Tiny_decodeWindow(JNIEnv *env, jobject self,
        jint fd, jint ordinal, jint expected, jlong start, jint duration) {
    (void)self;
    if (start < 0 || start > INT64_MAX / 1000000 || duration <= 0 || duration > 30000) return NULL;
    Ffmpeg api;
    if (open_api(&api) < 0) { close_api(&api); return NULL; }
    ExportInput input = {0};
    AVFormatContext *ctx = NULL;
    AVIOContext *io = NULL;
    AVCodecContext *codec = NULL;
    AVPacket *packet = NULL;
    AVFrame *frame = NULL;
    SwrContext *swr = NULL;
    jbyteArray result = NULL;
    int16_t *pcm = NULL, *scratch = NULL;
    // Resolve separately so a missing resampler never breaks media export.
#define PCM(name) __typeof__(&name) fn_##name = (__typeof__(&name))find_symbol(&api, #name)
    PCM(avcodec_find_decoder); PCM(avcodec_alloc_context3); PCM(avcodec_free_context);
    PCM(avcodec_parameters_to_context); PCM(avcodec_open2); PCM(avcodec_send_packet);
    PCM(avcodec_receive_frame); PCM(av_frame_alloc); PCM(av_frame_free);
    PCM(av_seek_frame); PCM(av_rescale_q); PCM(swr_alloc_set_opts2); PCM(swr_init);
    PCM(swr_convert); PCM(swr_free);
#undef PCM
    if (!fn_avcodec_find_decoder || !fn_avcodec_alloc_context3 || !fn_avcodec_free_context ||
        !fn_avcodec_parameters_to_context || !fn_avcodec_open2 || !fn_avcodec_send_packet ||
        !fn_avcodec_receive_frame || !fn_av_frame_alloc || !fn_av_frame_free ||
        !fn_av_seek_frame || !fn_av_rescale_q || !fn_swr_alloc_set_opts2 ||
        !fn_swr_init || !fn_swr_convert || !fn_swr_free) goto done;
    if (prepare_input(env, fd, &input) < 0 || open_input(&api, &input, &ctx, &io) < 0) goto done;
    AVStream *stream = NULL;
    int tracks = 0;
    for (unsigned i = 0; i < ctx->nb_streams; i++) {
        if (ctx->streams[i]->codecpar->codec_type == AVMEDIA_TYPE_AUDIO && tracks++ == ordinal)
            stream = ctx->streams[i];
    }
    if (!stream || (expected >= 0 && expected != tracks)) goto done;
    const AVCodec *decoder = fn_avcodec_find_decoder(stream->codecpar->codec_id);
    if (!decoder || !(codec = fn_avcodec_alloc_context3(decoder)) ||
        fn_avcodec_parameters_to_context(codec, stream->codecpar) < 0) goto done;
    codec->pkt_timebase = stream->time_base;
    if (fn_avcodec_open2(codec, decoder, NULL) < 0) goto done;
    const AVRational samples = {1, 16000};
    int64_t base = ctx->start_time == AV_NOPTS_VALUE ? 0 : ctx->start_time;
    if (base < -INT64_MAX/2 || base > INT64_MAX/2) goto done;
    if (start > 500 && fn_av_seek_frame(ctx, -1, base + (start - 500) * 1000, AVSEEK_FLAG_BACKWARD) < 0)
        goto done;
    int64_t origin = fn_av_rescale_q(base, AV_TIME_BASE_Q, samples) + start * 16;
    int limit = duration * 16, used = 0;
    pcm = calloc(limit, sizeof(*pcm));
    scratch = malloc(32768 * sizeof(*scratch));
    packet = api.av_packet_alloc();
    frame = fn_av_frame_alloc();
    if (!pcm || !scratch || !packet || !frame) goto done;
    int rate = 0, channels = 0, format = -1;
    for (int packets = 0; packets < 100000 && !cancelled(&input); packets++) {
        int status = api.av_read_frame(ctx, packet);
        int eof = status == AVERROR_EOF;
        if (!eof && status < 0) goto done;
        if (!eof && packet->stream_index != stream->index) {
            api.av_packet_unref(packet);
            continue;
        }
        status = fn_avcodec_send_packet(codec, eof ? NULL : packet);
        api.av_packet_unref(packet);
        if (status < 0) goto done;
        while ((status = fn_avcodec_receive_frame(codec, frame)) >= 0) {
            int64_t pts = frame->best_effort_timestamp;
            if (pts == AV_NOPTS_VALUE) goto done;
            int64_t pos = fn_av_rescale_q(pts, stream->time_base, samples);
            if (pos < -INT64_MAX/2 || pos > INT64_MAX/2) goto done;
            pos -= origin;
            if (pos >= limit) { used = limit; goto complete; }
            if (!swr) {
                AVChannelLayout mono = AV_CHANNEL_LAYOUT_MONO;
                rate = frame->sample_rate;
                channels = frame->ch_layout.nb_channels;
                format = frame->format;
                if (fn_swr_alloc_set_opts2(&swr, &mono, AV_SAMPLE_FMT_S16, 16000,
                    &frame->ch_layout, format, rate, 0, NULL) < 0 || fn_swr_init(swr) < 0) goto done;
            }
            if (frame->sample_rate != rate || frame->ch_layout.nb_channels != channels ||
                frame->format != format) goto done;
            uint8_t *out = (uint8_t *)scratch;
            int n = fn_swr_convert(swr, &out, 32768, (const uint8_t **)frame->extended_data, frame->nb_samples);
            if (n < 0 || n == 32768) goto done;
            if (pos + n <= 0) continue;
            int skip = pos < 0 ? (int)-pos : 0;
            int index = (int)pos + skip;
            int count = FFMIN(n - skip, limit - index);
            memcpy(pcm + index, scratch + skip, count * sizeof(*pcm));
            used = FFMAX(used, index + count);
            if (used >= limit) goto complete;
        }
        if (status != AVERROR(EAGAIN) && status != AVERROR_EOF) goto done;
        if (eof) goto complete;
    }
    goto done;
complete:
    if (!cancelled(&input)) {
        result = (*env)->NewByteArray(env, used * 2);
        if (result && used) (*env)->SetByteArrayRegion(env, result, 0, used * 2, (jbyte *)pcm);
    }
done:
    free(pcm);
    free(scratch);
    if (swr) fn_swr_free(&swr);
    if (frame) fn_av_frame_free(&frame);
    if (packet) api.av_packet_free(&packet);
    if (codec) fn_avcodec_free_context(&codec);
    close_input(&api, &ctx, &io, &input);
    close_api(&api);
    return result;
}
