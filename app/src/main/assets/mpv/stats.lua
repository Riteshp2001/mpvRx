-- SPDX-License-Identifier: GPL-2.0-or-later
-- mpv master after v0.42.0: https://github.com/mpv-player/mpv/blob/d11ffba253def00b5172c4b8b47e6b2eb765cae1/player/lua/stats.lua
-- FongMi additions: https://github.com/FongMi/mpv/blob/89fd62b025ea20813a190be6d42fef1a1910f8a4/player/lua/stats.lua
-- mpvRx adds explicit page selection and acknowledged console/overlay coordination.
-- Display some stats.
--
-- Please consult the readme for information about usage and configuration:
-- https://github.com/Argon-/mpv-stats
--
-- Please note: not every property is always available and therefore not always
-- visible.

local mp = require 'mp'
local utils = require 'mp.utils'
local input = require 'mp.input'

local labels = {}
local case_fold = {}

-- The English source is also the fallback when the script runs outside mpvRx.
local function tr(text)
    return labels[text] or text
end

local function search_lower(text)
    return (text:lower():gsub("[\194-\244][\128-\191]+", case_fold))
end

-- Options
local o = {
    -- Default key bindings
    key_page_1 = "1",
    key_page_2 = "2",
    key_page_3 = "3",
    key_page_4 = "4",
    key_page_5 = "5",
    key_page_6 = "6",
    key_page_7 = "7",
    key_page_0 = "0",
    -- For pages which support scrolling
    key_scroll_up = "UP",
    key_scroll_down = "DOWN",
    key_search = "/",
    key_exit = "ESC",
    scroll_lines = 1,

    duration = 4,
    redraw_delay = 1,                -- acts as duration in the toggling case
    sync_window = 5,                 -- seconds the sync values are averaged over
    ass_formatting = true,
    persistent_overlay = false,      -- whether the stats can be overwritten by other output
    filter_params_max_length = 100,  -- show one filter per line if list exceeds this length
    file_tag_max_length = 128,       -- only show file tags shorter than this length in bytes
    file_tag_max_count = 16,         -- only show the first x file tags
    show_frame_info = false,         -- whether to show the current frame info
    term_clip = true,
    track_info_selected_only = true, -- only show selected track info
    debug = false,

    -- Graph options and style
    plot_perfdata = false,
    plot_cache = true,
    plot_tonemapping_lut = false,
    plot_sync_dashes = false,
    plot_sync_band = false,
    plot_sync_every_frame = false,
    global_max = true,
    flush_graph_data = true,         -- clear data buffers when toggling
    plot_bg_border_color = "0000FF",
    plot_bg_color = "262626",
    plot_color = "FFFFFF",
    plot_bg_border_width = 1.25,

    -- Text style
    font = "",
    font_mono = "monospace",   -- monospaced digits are sufficient
    font_size = 20,
    font_color = "",
    border_size = 1.65,
    border_color = "",
    shadow_x_offset = math.huge,
    shadow_y_offset = math.huge,
    shadow_color = "",
    alpha = "11",
    vidscale = "auto",

    -- Custom header for ASS tags to style the text output.
    -- Specifying this will ignore the text style values above and just
    -- use this string instead.
    custom_header = "",

    -- Text formatting
    -- With ASS
    ass_nl = "\\N",
    ass_indent = "\\h\\h\\h\\h\\h",
    ass_prefix_sep = "\\h\\h",
    ass_b1 = "{\\b1}",
    ass_b0 = "{\\b0}",
    ass_it1 = "{\\i1}",
    ass_it0 = "{\\i0}",
    -- Without ASS
    no_ass_nl = "\n",
    no_ass_indent = "    ",
    no_ass_prefix_sep = " ",
    no_ass_b1 = "\027[1m",
    no_ass_b0 = "\027[0m",
    no_ass_it1 = "\027[3m",
    no_ass_it0 = "\027[0m",

    bindlist = "no",  -- print page 4 to the terminal on startup and quit mpv
}

local update_scale
require "mp.options".read_options(o, "stats", function ()
    o.sync_window = math.max(o.sync_window, 1)
    update_scale()
end)
o.sync_window = math.max(o.sync_window, 1)

local format = string.format
local max = math.max
local min = math.min

-- Scaled metrics
local font_size = o.font_size
local border_size = o.border_size
local shadow_x_offset = o.shadow_x_offset
local shadow_y_offset = o.shadow_y_offset
local plot_bg_border_width = o.plot_bg_border_width
-- Timer used for redrawing (toggling) and clearing the screen (oneshot)
local display_timer = nil
local stats_visible = false
local before_page_render = function() return true end
local statistics_hidden = function() end
local statistics_search_active = false
local android_stats = {}
-- Timer used to update cache stats.
local cache_recorder_timer
-- Current page and <page key>:<page function> mappings
local curr_page = o.key_page_1
local pages = {}
local scroll_bound = false
local searched_text
local tm_viz_prev = nil
local overlay = false
-- Save these sequences locally as we'll need them a lot
local ass_start = mp.get_property_osd("osd-ass-cc/0")
local ass_stop = mp.get_property_osd("osd-ass-cc/1")
-- Ring buffers for the values used to construct a graph.
-- .pos denotes the current position, .len the buffer length
-- .max is the max value in the corresponding buffer
local cache_ahead_buf, cache_speed_buf
local sync_props = {"avsync", "vo-presentation-delay",
                    "video-speed-correction", "audio-speed-correction",
                    "vsync-ratio", "vsync-jitter",
                    "frame-drop-count", "decoder-frame-drop-count",
                    "vo-delayed-frame-count", "mistimed-frame-count"}
local sync
local function init_sync()
    sync = {now = 0}
    for _, prop in ipairs(sync_props) do
        sync[prop] = {head = 1, tail = 0, time = {}, value = {}}
    end
end
init_sync()
local perf_buffers = {}
local process_key_binding

local property_cache = {}

local function get_property_cached(name, def)
    if property_cache[name] ~= nil then
        return property_cache[name]
    end
    return def
end

local function graph_add_value(graph, value)
    graph.pos = (graph.pos % graph.len) + 1
    graph[graph.pos] = value
    graph.max = max(graph.max, value)
end

local function no_ASS(t)
    if not o.use_ass then
        return t
    elseif not overlay then
        -- mp.osd_message supports ass-escape using osd-ass-cc/{0|1}
        return ass_stop .. t .. ass_start
    else
        return mp.command_native({"escape-ass", tostring(t)})
    end
end

local function label(text)
    return no_ASS(tr(text))
end

local function bold(t)
    return o.b1 .. t .. o.b0
end


local function it(t)
    return o.it1 .. t .. o.it0
end


local function text_style()
    if not o.use_ass then
        return ""
    end
    if o.custom_header and o.custom_header ~= "" then
        return o.custom_header
    else
        local style = "{\\r\\an7\\fs" .. font_size .. "\\bord" .. border_size

        if o.font ~= "" then
            style = style .. "\\fn" .. o.font
        end

        if o.font_color ~= "" then
            style = style .. "\\1c&H" .. o.font_color .. "&\\1a&H" .. o.alpha .. "&"
        end

        if o.border_color ~= "" then
            style = style .. "\\3c&H" .. o.border_color .. "&\\3a&H" .. o.alpha .. "&"
        end

        if o.shadow_color ~= "" then
            style = style .. "\\4c&H" .. o.shadow_color .. "&\\4a&H" .. o.alpha .. "&"
        end

        if o.shadow_x_offset < math.huge then
            style = style .. "\\xshad" .. shadow_x_offset
        end

        if o.shadow_y_offset < math.huge then
            style = style .. "\\yshad" .. shadow_y_offset
        end

        return style .. "}"
    end
end


local function has_vo_window()
    -- Keep ASS formatting while the VO is being switched.
    return mp.get_property("current-vo") and mp.get_property_native("video-osd")
end


-- Generate a graph from the given values.
-- Returns an ASS formatted vector drawing as string.
--
-- values: Array/table of numbers representing the data. Used like a ring buffer
--         it will get iterated backwards `len` times starting at position `i`.
-- i     : Index of the latest data value in `values`.
-- len   : The length/amount of numbers in `values`.
-- v_max : The maximum number in `values`. It is used to scale all data
--         values to a range of 0 to `v_max`.
-- v_avg : The average number in `values`. It is used to try and center graphs
--         if possible. May be left as nil
-- scale : A value that will be multiplied with all data values.
-- x_tics: Horizontal width multiplier for the steps
local function generate_graph(values, i, len, v_max, v_avg, scale, x_tics)
    -- Check if at least one value exists
    if not values[i] then
        return ""
    end

    local x_max = (len - 1) * x_tics
    local y_offset = border_size
    local y_max = font_size * 0.66
    local x = 0

    if v_max > 0 then
        -- try and center the graph if possible, but avoid going above `scale`
        if v_avg and v_avg > 0 then
            scale = min(scale, v_max / (2 * v_avg))
        end
        scale = scale * y_max / v_max
    end  -- else if v_max==0 then all values are 0 and scale doesn't matter

    local s = {format("m 0 0 n %f %f l ", x, y_max - scale * values[i])}
    i = ((i - 2) % len) + 1

    for _ = 1, len - 1 do
        if values[i] then
            x = x - x_tics
            s[#s+1] = format("%f %f ", x, y_max - scale * values[i])
        end
        i = ((i - 2) % len) + 1
    end

    s[#s+1] = format("%f %f %f %f", x, y_max, 0, y_max)

    local bg_box = format("{\\bord%f}{\\3c&H%s&}{\\1c&H%s&}m 0 %f l %f %f %f 0 0 0",
                          plot_bg_border_width, o.plot_bg_border_color, o.plot_bg_color,
                          y_max, x_max, y_max, x_max)
    return format("%s{\\rDefault}{\\pbo%f}{\\shad0}{\\alpha&H00}{\\p1}%s{\\p0}" ..
                  "{\\bord0}{\\1c&H%s}{\\p1}%s{\\p0}%s",
                  o.prefix_sep, y_offset, bg_box, o.plot_color, table.concat(s), text_style())
end


local function append(s, str, attr)
    if not str then
        return false
    end
    attr.prefix_sep = attr.prefix_sep or o.prefix_sep
    attr.indent = attr.indent or o.indent
    attr.nl = attr.nl or o.nl
    attr.suffix = attr.suffix or ""
    attr.prefix = attr.prefix or ""
    attr.no_prefix_markup = attr.no_prefix_markup or false
    attr.prefix = attr.no_prefix_markup and attr.prefix or bold(attr.prefix)

    local index = #s + (attr.nl == "" and 0 or 1)
    s[index] = s[index] or ""
    s[index] = s[index] .. format("%s%s%s%s%s%s", attr.nl, attr.indent,
                     attr.prefix, attr.prefix_sep, no_ASS(str), attr.suffix)
    return true
end


-- Format and append a property.
-- A property whose value is either `nil` or empty (hereafter called "invalid")
-- is skipped and not appended.
-- Returns `false` in case nothing was appended, otherwise `true`.
--
-- s      : Table containing strings.
-- prop   : The property to query and format (based on its OSD representation).
-- attr   : Optional table to overwrite certain (formatting) attributes for
--          this property.
-- exclude: Optional table containing keys which are considered invalid values
--          for this property. Specifying this will replace empty string as
--          default invalid value (nil is always invalid).
-- cached : If true, use get_property_cached instead of get_property_osd
local function append_property(s, prop, attr, excluded, cached)
    excluded = excluded or {[""] = true}
    local ret
    if cached then
        ret = get_property_cached(prop)
    else
        ret = mp.get_property_osd(prop)
    end
    if not ret or excluded[ret] then
        if o.debug then
            print("No value for property: " .. prop)
        end
        return false
    end
    return append(s, ret, attr)
end

-- Call fn with every value a sync property had in the last o.sync_window
-- seconds, and the time it held from and to.
local function sync_values(prop, fn)
    local samples, start = sync[prop], sync.now - o.sync_window
    for i = samples.head, samples.tail do
        local from, to = max(samples.time[i], start), samples.time[i + 1] or sync.now
        if samples.value[i] and from < to then
            fn(samples.value[i], from, to)
        end
    end
end

-- Return the mean and the standard deviation of a sync property over the
-- last o.sync_window seconds.
local function sync_mean_dev(prop)
    local time, sum = 0, 0
    sync_values(prop, function(value, from, to)
        time = time + to - from
        sum = sum + value * (to - from)
    end)
    if time == 0 then
        return
    end
    local mean, squares = sum / time, 0
    sync_values(prop, function(value, from, to)
        squares = squares + (value - mean) ^ 2 * (to - from)
    end)
    return mean, math.sqrt(squares / time)
end

local sync_units = {
    ["avsync"] = {offset = 0, scale = 1e3, digits = 2, suffix = " ms"},
    ["vo-presentation-delay"] = {offset = 0, scale = 1e3, digits = 2, suffix = " ms"},
    ["video-speed-correction"] = {offset = 1, scale = 100, digits = 4, suffix = "%"},
    ["audio-speed-correction"] = {offset = 1, scale = 100, digits = 4, suffix = "%"},
    ["vsync-ratio"] = {offset = 0, scale = 1, digits = 3, suffix = "", unsigned = true},
    ["vsync-jitter"] = {offset = 0, scale = 1, digits = 4, suffix = "", unsigned = true},
}

local function append_sync(s, prop, attr)
    local value, unit = mp.get_property_number(prop), sync_units[prop]
    if not value then
        return false
    end
    local mean, dev = sync_mean_dev(prop)
    local text = format("%" .. (unit.unsigned and "" or "+") .. "." .. unit.digits .. "f",
                        ((mean or value) - unit.offset) * unit.scale)
    if dev then
        text = text .. format(" ±%." .. unit.digits .. "f", dev * unit.scale)
    end
    attr.suffix = unit.suffix
    return append(s, text, attr)
end

-- Cover lo to hi with four divisions of a round size. Returns the index of the first and the size.
local function graph_range(lo, hi, min_div, unsigned)
    -- A division of half the extent of the values holds them and none below
    -- a quarter of it does, so one of the five from that quarter on fits.
    local pow = 10 ^ math.floor(math.log(max((hi - lo) / 4, min_div)) / math.log(10))
    for _, mantissa in ipairs({1, 2, 5, 10, 20}) do
        local div = mantissa * pow
        local first = math.floor((lo + hi) / 2 / div + 0.5) - 2
        if unsigned then
            first = max(first, 0)
        end
        if div >= min_div and first * div <= lo and hi <= (first + 4) * div then
            return first, div
        end
    end
end

local sync_colors = {surface = "19191A", grid = "353838", zero = "818789", label = "B7C2C3",
                     trace = "E58739"}

local sync_marks = {
    {color = "3B3BD0", props = {"frame-drop-count", "decoder-frame-drop-count"}},
    {color = "5A83EC", props = {"vo-delayed-frame-count"}},
    {color = "19B2FA", props = {"mistimed-frame-count"}},
}

-- The time between grid lines, 1, 2 or 5 times a power of ten with six of them at most.
local function graph_time_step(window)
    local pow = 10 ^ math.floor(math.log(window / 6) / math.log(10))
    for _, mantissa in ipairs({1, 2, 5, 10}) do
        if window <= 6 * mantissa * pow then
            return mantissa * pow
        end
    end
end

-- Returns the y below the graph, or nil if there is no value to show.
local function sync_graph(events, prop, title, x, y, width, last)
    local unit, lo, hi, count, newest = sync_units[prop], math.huge, -math.huge, 0
    sync_values(prop, function(value)
        lo = min(lo, value)
        hi = max(hi, value)
        count = count + 1
        newest = value
    end)
    if count == 0 then
        return
    end
    -- A division is 20 times the last shown digit or more.
    local base, div = graph_range((lo - unit.offset) * unit.scale,
                                  (hi - unit.offset) * unit.scale, 2 * 10 ^ (1 - unit.digits),
                                  unit.unsigned)
    lo, hi = base * div, (base + 4) * div

    local fs = font_size
    local strip, labels_w, h, line, hair = fs * 1.3, fs * 3.2, fs * 4.1, fs / 10, fs / 20
    local hist_w = fs * 4.8
    local plot_w = width - labels_w - hist_w
    -- The drawings are relative to the upper left corner of the plot.
    local px, py = x + labels_w, y + fs * 0.4 + strip
    local start = sync.now - o.sync_window
    local function pos_x(time)
        return (time - start) / o.sync_window * plot_w
    end
    local function pos_y(value)
        return h * (hi - (value - unit.offset) * unit.scale) / (hi - lo)
    end
    -- The Default style is not affected by the OSD options of the user.
    local function draw(color, alpha, shapes)
        events[#events+1] = format("{\\rDefault\\an7\\pos(%.2f,%.2f)\\bord0\\shad0\\1c&H%s&" ..
                                   "\\1a&H%s&\\p1}", px, py, color, alpha) .. shapes .. "{\\p0}"
    end
    local function point(dx, dy)
        return format("%.2f %.2f ", dx, dy)
    end
    local function rect(x0, y0, x1, y1)
        return "m " .. point(x0, y0) .. "l " .. point(x1, y0) .. point(x1, y1) .. point(x0, y1)
    end
    -- The first alignment and position of an event count.
    local function text(align, tx, ty, tags, str)
        events[#events+1] = format("{\\an%d\\pos(%.2f,%.2f)}%s{%s}%s", align, tx, ty, text_style(),
                                   tags, str)
    end

    draw(sync_colors.surface, "18", rect(0, -strip, plot_w + hist_w, h))
    local grid = {}
    for i = 1, 3 do
        grid[#grid+1] = rect(0, h * i / 4 - hair / 2, plot_w, h * i / 4 + hair / 2)
    end
    local step = graph_time_step(o.sync_window)
    for i = 1, math.ceil(o.sync_window / step) - 1 do
        local gx = plot_w * (1 - i * step / o.sync_window)
        grid[#grid+1] = rect(gx - hair / 2, 0, gx + hair / 2, h)
    end
    draw(sync_colors.grid, "00", table.concat(grid))
    if o.plot_sync_band then
        local mean, dev = sync_mean_dev(prop)
        local my = pos_y(mean)
        draw(sync_colors.trace, "D0", rect(0, max(pos_y(mean + dev), 0), plot_w,
                                           min(pos_y(mean - dev), h)))
        draw(sync_colors.label, "60", rect(0, my - hair / 2, plot_w, my + hair / 2))
    end
    if lo < 0 and hi > 0 then
        local zero = h * hi / (hi - lo)
        draw(sync_colors.zero, "00", rect(0, zero - hair / 2, plot_w, zero + hair / 2))
    end

    -- The columns are fixed in time, so that a trace keeps its shape when it moves on.
    local cols = 400
    local col_time = o.sync_window / cols
    local top, bottom = {}, {}
    local function column(time)
        return math.floor(time / col_time)
    end
    sync_values(prop, function(value, from, to)
        local vy = pos_y(value)
        for col = column(from), column(to) do
            top[col] = min(top[col] or vy, vy - line / 2)
            bottom[col] = max(bottom[col] or vy, vy + line / 2)
        end
    end)
    local function col_x(col)
        return min(max(pos_x(col * col_time), 0), plot_w)
    end
    local function outline(upper, upper_offset, lower, lower_offset)
        local path = {}
        local col = column(start)
        while col <= column(sync.now) do
            if top[col] then
                local first = col
                while top[col + 1] do
                    col = col + 1
                end
                path[#path+1] = "m " .. point(col_x(first), upper[first] + upper_offset) .. "l "
                for i = first, col do
                    path[#path+1] = point(col_x(i + 0.5), upper[i] + upper_offset)
                end
                path[#path+1] = point(col_x(col + 1), upper[col] + upper_offset)
                path[#path+1] = point(col_x(col + 1), lower[col] + lower_offset)
                for i = col, first, -1 do
                    path[#path+1] = point(col_x(i + 0.5), lower[i] + lower_offset)
                end
                path[#path+1] = point(col_x(first), lower[first] + lower_offset)
            end
            col = col + 1
        end
        return table.concat(path)
    end
    if count > cols then
        -- More values than columns fill their extent. Both edges of it and a
        -- wash between them keep it from becoming a block.
        draw(sync_colors.trace, "B0", outline(top, 0, bottom, 0))
        draw(sync_colors.trace, "00",
             outline(top, 0, top, line) .. outline(bottom, -line, bottom, 0))
    elseif o.plot_sync_dashes then
        local dashes = {}
        sync_values(prop, function(value, from, to)
            local vy = pos_y(value)
            dashes[#dashes+1] = rect(pos_x(from), vy - line * 0.625,
                                     max(pos_x(to) - hair, pos_x(from) + line), vy + line * 0.625)
        end)
        draw(sync_colors.trace, "00", table.concat(dashes))
    else
        draw(sync_colors.trace, "00", outline(top, 0, bottom, 0))
    end
    local function dot(r)
        local cx, cy, k = plot_w - fs * 0.3, pos_y(newest), r * 0.5523
        return "m " .. point(cx - r, cy) ..
               "b " .. point(cx - r, cy - k) .. point(cx - k, cy - r) .. point(cx, cy - r) ..
               "b " .. point(cx + k, cy - r) .. point(cx + r, cy - k) .. point(cx + r, cy) ..
               "b " .. point(cx + r, cy + k) .. point(cx + k, cy + r) .. point(cx, cy + r) ..
               "b " .. point(cx - k, cy + r) .. point(cx - r, cy + k) .. point(cx - r, cy)
    end
    draw(sync_colors.surface, "00", dot(fs * 0.3))
    draw(sync_colors.trace, "00", dot(fs * 0.2))

    -- The share of the time at each value, as bars to the right of the plot.
    draw(sync_colors.grid, "00", rect(plot_w - hair / 2, 0, plot_w + hair / 2, h))
    local bins, share, peak = 20, {}, 0
    sync_values(prop, function(value, from, to)
        local bin = min(math.floor(pos_y(value) / h * bins), bins - 1)
        share[bin] = (share[bin] or 0) + to - from
        peak = max(peak, share[bin])
    end)
    local bars = {}
    for bin = 0, bins - 1 do
        if share[bin] then
            local bx, length = plot_w + hair * 7, share[bin] / peak * (hist_w - hair * 14)
            bars[#bars+1] = rect(bx, h * bin / bins + hair, bx + max(length, line),
                                 h * (bin + 1) / bins - hair)
        end
    end
    draw(sync_colors.trace, "40", table.concat(bars))

    for _, mark in ipairs(sync_marks) do
        local ticks = {}
        for _, counter in ipairs(mark.props) do
            local samples = sync[counter]
            for i = samples.head + 1, samples.tail do
                local value, prev = samples.value[i], samples.value[i - 1]
                if value and prev and value > prev and samples.time[i] >= start then
                    local tx = pos_x(samples.time[i])
                    ticks[#ticks+1] = rect(tx - hair * 1.5, 0, tx + hair * 1.5, fs * 0.45)
                end
            end
        end
        if #ticks > 0 then
            draw(mark.color, "00", table.concat(ticks))
        end
    end

    text(7, px + fs * 0.4, py - strip + fs * 0.15, "", title)
    local small = format("\\fs%.2f\\1c&H%s&", fs * 0.7, sync_colors.label)
    for i = 0, 4 do
        local value = (base + 4 - i) * div
        text(6, px - fs * 0.35, py + h * i / 4, small,
             format("%" .. ((value == 0 or unit.unsigned) and "" or "+") .. "g", value))
    end
    if not last then
        return py + h
    end
    for i = -math.floor(o.sync_window / step), 0 do
        text(8, px + plot_w * (1 + i * step / o.sync_window), py + h + fs * 0.1, small,
             format("%g s", i * step))
    end
    return py + h + fs * 1.1
end

local function sorted_keys(t, comp_fn)
    local keys = {}
    for k,_ in pairs(t) do
        keys[#keys+1] = k
    end
    table.sort(keys, comp_fn)
    return keys
end

local function scroll_hint(search)
    local hint = search and format(tr("(Swipe or scroll with %s/%s; search with %s)"),
                                   o.key_scroll_up, o.key_scroll_down, o.key_search)
        or format(tr("(Swipe or scroll with %s/%s)"), o.key_scroll_up, o.key_scroll_down)
    hint = no_ASS(hint)
    if not o.use_ass then return " " .. hint end
    return format(" {\\fs%s}%s{\\fs%s}", font_size * 0.66, hint, font_size)
end

local function append_perfdata(header, s, dedicated_page)
    local vo_p = mp.get_property_native("vo-passes")
    if not vo_p then
        return
    end

    -- Sums of all last/avg/peak values
    local last_s, avg_s, peak_s = {}, {}, {}
    for frame, data in pairs(vo_p) do
        last_s[frame], avg_s[frame], peak_s[frame] = 0, 0, 0
        for _, pass in ipairs(data) do
            last_s[frame] = last_s[frame] + pass["last"]
            avg_s[frame]  = avg_s[frame]  + pass["avg"]
            peak_s[frame] = peak_s[frame] + pass["peak"]
        end
    end

    -- Pretty print measured time
    local function pp(i)
        -- rescale to microseconds for a saner display
        return format("%5d", i / 1000)
    end

    -- Format n/m with a font weight based on the ratio
    local function p(n, m)
        local i = 0
        if m > 0 then
            i = tonumber(n) / m
        end
        -- Calculate font weight. 100 is minimum, 400 is normal, 700 bold, 900 is max
        local w = (700 * math.sqrt(i)) + 200
        if not o.use_ass then
            local str = format("%3d%%", i * 100)
            return w >= 700 and bold(str) or str
        end
        return format("{\\b%d}%3d%%{\\b0}", w, i * 100)
    end

    local font_small = o.use_ass and format("{\\fs%s}", font_size * 0.66) or ""
    local font_normal = o.use_ass and format("{\\fs%s}", font_size) or ""
    local font = o.use_ass and format("{\\fn%s}", o.font) or ""
    local font_mono = o.use_ass and format("{\\fn%s}", o.font_mono) or ""
    local indent = o.use_ass and "\\h" or " "

    -- ensure that the fixed title is one element and every scrollable line is
    -- also one single element.
    local h = dedicated_page and header or s
    h[#h+1] = format("%s%s%s%s%s%s%s%s",
                     dedicated_page and "" or o.nl, dedicated_page and "" or o.indent,
                     bold(label("Frame Timings:")), o.prefix_sep, font_small,
                     tr("(last/average/peak μs)"), font_normal,
                     dedicated_page and scroll_hint() or "")

    for _,frame in ipairs(sorted_keys(vo_p)) do  -- ensure fixed display order
        local data = vo_p[frame]
        local f = "%s%s%s%s%s / %s / %s %s%s%s%s%s%s"

        if dedicated_page then
            s[#s+1] = format("%s%s%s:", o.nl, o.indent,
                             bold(label((frame:gsub("^%l", string.upper)))))

            for _, pass in ipairs(data) do
                s[#s+1] = format(f, o.nl, o.indent, o.indent,
                                 font_mono, pp(pass["last"]),
                                 pp(pass["avg"]), pp(pass["peak"]),
                                 o.prefix_sep .. indent, p(pass["last"], last_s[frame]),
                                 font, o.prefix_sep, o.prefix_sep, pass["desc"])

                if o.plot_perfdata and o.use_ass then
                    -- use the same line that was already started for this iteration
                    s[#s] = s[#s] ..
                              generate_graph(pass["samples"], pass["count"],
                                             pass["count"], pass["peak"],
                                             pass["avg"], 0.9, 0.25)
                end
            end

            -- Print sum of timing values as tr("Total")
            s[#s+1] = format(f, o.nl, o.indent, o.indent,
                             font_mono, pp(last_s[frame]),
                             pp(avg_s[frame]), pp(peak_s[frame]),
                             o.prefix_sep, bold(label("Total")), font, "", "", "")
        else
            -- for the simplified view, we just print the sum of each pass
            s[#s+1] = format(f, o.nl, o.indent, o.indent, font_mono,
                            pp(last_s[frame]), pp(avg_s[frame]), pp(peak_s[frame]),
                            "", "", font, o.prefix_sep, o.prefix_sep,
                            label((frame:gsub("^%l", string.upper))))
        end
    end
end

-- command prefix tokens to strip - includes generic property commands
local cmd_prefixes = {
    osd_auto=1, no_osd=1, osd_bar=1, osd_msg=1, osd_msg_bar=1, raw=1, sync=1,
    async=1, expand_properties=1, repeatable=1, nonrepeatable=1, nonscalable=1,
    set=1, add=1, multiply=1, toggle=1, cycle=1, cycle_values=1, ["!reverse"]=1,
    change_list=1,
}
-- commands/writable-properties prefix sub-words (followed by -) to strip
local name_prefixes = {
    define=1, delete=1, enable=1, disable=1, dump=1, write=1, drop=1, revert=1,
    ab=1, hr=1, secondary=1, current=1,
}
-- extract a command "subject" from a command string, by removing all
-- generic prefix tokens and then returning the first interesting sub-word
-- of the next token. For target-script name we also check another token.
-- The tokenizer works fine for things we care about - valid mpv commands,
-- properties and script names, possibly quoted, white-space[s]-separated.
-- It's decent in practice, and worst case is "incorrect" subject.
local function cmd_subject(cmd)
    cmd = cmd:gsub(";.*", ""):gsub("%-", "_")  -- only first cmd, s/-/_/
    local TOKEN = '^%s*["\']?([%w_!]*)'  -- captures+ends before (maybe) final "
    local tok, sname, subw

    repeat tok, cmd = cmd:match(TOKEN .. '["\']?(.*)')
    until not cmd_prefixes[tok]
    -- tok is the 1st non-generic command/property name token, cmd is the rest

    sname = tok == "script_message_to" and cmd:match(TOKEN)
         or tok == "script_binding" and cmd:match(TOKEN .. "/")
    if sname and sname ~= "" then
        return "script: " .. sname
    end

    -- return the first sub-word of tok which is not a useless prefix
    repeat subw, tok = tok:match("([^_]*)_?(.*)")
    until tok == "" or not name_prefixes[subw]
    return subw:len() > 1 and subw or tr("[unknown]")
end

-- key names are valid UTF-8, ascii7 except maybe the last/only codepoint.
-- we count codepoints and ignore wcwidth. no need for grapheme clusters.
-- our error for alignment is at most one cell (if last CP is double-width).
-- (if k was valid but arbitrary: we'd count all bytes <0x80 or >=0xc0)
local function keyname_cells(k)
    local klen = k:len()
    if klen > 1 and k:byte(klen) >= 0x80 then  -- last/only CP is not ascii7
        repeat klen = klen-1
        until klen == 1 or k:byte(klen) >= 0xc0  -- last CP begins at klen
    end
    return klen
end

local gesture_reference = {
    {"Video player", {
        {"Tap", "Show/hide controls; mapped tap zones take priority."},
        {"Left / center / right tap zones", "Configured seek, play/pause, custom or no action."},
        {"Center single-tap action", "Only the middle 30% of the screen's height."},
        {"Double-tap seek / repeat taps", "Extend a seek burst unless strict pairs are enabled."},
        {"Swipe left / right", "Seek backward / forward when enabled."},
        {"Tap / drag the seekbar", "Seek to the selected playback position."},
        {"Left-side swipe up / down", "Brightness; volume/brightness sides can be swapped."},
        {"Right-side swipe up / down", "Volume and configured boost; sides can be swapped."},
        {"Center swipe up", "Open the playlist when a queue is available."},
        {"Center swipe down", "Minimize when the video mini-player is enabled."},
        {"Pinch video", "Zoom when pinch-to-zoom is enabled."},
        {"Two-finger drag", "Pan video when pan-and-zoom is enabled."},
        {"Locked player", "Tap reveals controls; playback gestures are blocked."},
    }},
    {"Hold-speed gestures", {
        {"Hold video while playing", "Use the configured temporary speed preset."},
        {"Hold + drag left / right", "Choose another configured speed preset."},
        {"Hold + swipe up", "Lock the gesture speed after release."},
        {"Hold + swipe down after locking", "Unlock and restore the default speed."},
        {"Release without locking", "Restore the speed used before the hold."},
    }},
    {"Subtitles", {
        {"Hold a subtitle + drag up / down", "Move the touched primary or secondary subtitle."},
        {"Hold center + drag up / down", "Move the primary subtitle when enabled."},
        {"Pinch on a subtitle", "Resize that track; linked mode resizes both."},
        {"Hold subtitle + second-finger pinch", "Resize the held track without changing the target."},
        {"Swipe primary subtitle left / right", "Previous / next dialog; direction can be inverted."},
        {"Subtitle settings / delay open", "Playback gestures work on the uncovered video."},
    }},
    {"Music and lyrics", {
        {"Swipe artwork left / right", "Next / previous song; not visualizer or audiobook."},
        {"Hold artwork / visualizer", "Open visualizer styles."},
        {"Tap visualizer", "Show / hide the visualizer."},
        {"Visualizer double-tap zones", "Run the configured playback action."},
        {"Album artwork double-tap", "Playback and seeking are intentionally disabled."},
        {"Tap a synchronized lyric line", "Seek to the line outside fullscreen lyrics."},
        {"Hold the codec chip", "Open audio information."},
    }},
    {"Mini-player and messages", {
        {"Tap mini-player / swipe up", "Expand the player."},
        {"Drag the expanded music sheet down", "Return to the mini-player."},
        {"Swipe mini-player sideways", "Dismiss the mini-player."},
        {"Swipe statistics up / down", "Scroll this statistics page."},
        {"Swipe an app toast sideways", "Dismiss the toast."},
    }},
    {"Control long-press shortcuts", {
        {"Hold chapter / bookmark control", "Add a playback bookmark."},
        {"Hold HDR / motion control", "Open HDR output / motion settings."},
        {"Hold zoom control", "Reset video zoom."},
        {"Hold aspect ratio control", "Open aspect ratio options."},
        {"Hold audio / subtitle control", "Open audio delay / subtitle delay."},
        {"Hold More", "Open video filters."},
        {"Hold frame / snapshot control", "Open frame navigation."},
        {"Hold ambient / post-processing", "Open the matching effect settings."},
        {"Hold a custom button", "Run its configured long-press action."},
    }},
}

local gesture_group_icons = {
    ["Video player"] = "\238\132\129",
    ["Hold-speed gestures"] = "\238\128\134",
    ["Subtitles"] = "\238\132\135",
    ["Music and lyrics"] = "\238\132\134",
    ["Mini-player and messages"] = "\238\132\146",
    ["Control long-press shortcuts"] = "\238\132\130",
}

local function get_gesture_info_lines()
    local lines = {}
    for _, group in ipairs(gesture_reference) do
        local matches = {}
        for _, gesture in ipairs(group[2]) do
            local search = search_lower(table.concat({tr("Gestures"), tr(group[1]), tr(gesture[1]),
                tr(gesture[2]), "gestures", group[1], gesture[1], gesture[2]}, " "))
            if searched_text == nil or search:find(searched_text, 1, true) then
                matches[#matches + 1] = gesture
            end
        end
        if #matches > 0 then
            if #lines == 0 then
                append(lines, "", {prefix=label("Gestures"), indent=""})
                append(lines, tr("Availability and tap actions follow Settings."), {indent=""})
            end
            local title = bold(label(group[1]))
            if o.use_ass then
                title = format("{\\fnmpv-osd-symbols}%s{\\fn%s}%s%s",
                               gesture_group_icons[group[1]], o.font, o.prefix_sep, title)
            end
            append(lines, "", {prefix=title, no_prefix_markup=true, indent="", nl=o.nl .. o.nl})
            for _, gesture in ipairs(matches) do
                append(lines, "", {prefix=label(gesture[1]), prefix_sep=""})
                append(lines, tr(gesture[2]), {indent=o.indent .. o.indent})
            end
        end
    end
    return lines
end

local function get_kbinfo_lines()
    -- active keys: only highest priority of each key, and not our (stats) keys
    local bindings = mp.get_property_native("input-bindings", {})
    local active = {}  -- map: key-name -> bind-info
    for _, bind in pairs(bindings) do
        if bind.priority >= 0 and (
               not active[bind.key] or
               (active[bind.key].is_weak and not bind.is_weak) or
               (bind.is_weak == active[bind.key].is_weak and
                bind.priority > active[bind.key].priority)
           ) and not bind.cmd:find("script-binding stats/__forced_", 1, true)
           and bind.section ~= "input_forced_console"
        then
            active[bind.key] = bind
        end
    end

    -- make an array, find max key len, add sort keys (.subject/.mods[_count])
    local ordered = {}
    local kspaces = ""  -- as many spaces as the longest key name
    for _, bind in pairs(active) do
        bind.subject = cmd_subject(bind.cmd)
        if bind.subject ~= "ignore" and (
                searched_text == nil or
                search_lower(bind.key .. bind.cmd .. (bind.comment or "")):find(searched_text, 1, true)
            )
        then
            ordered[#ordered+1] = bind
            _,_, bind.mods = bind.key:find("(.*)%+.")
            _, bind.mods_count = bind.key:gsub("%+.", "")
            if bind.key:len() > kspaces:len() then
                kspaces = string.rep(" ", bind.key:len())
            end
        end
    end

    local function align_right(key)
        return kspaces:sub(keyname_cells(key)) .. key
    end

    -- sort by: subject, mod(ifier)s count, mods, key-len, lowercase-key, key
    table.sort(ordered, function(a, b)
        if a.subject ~= b.subject then
            return a.subject < b.subject
        elseif a.mods_count ~= b.mods_count then
            return a.mods_count < b.mods_count
        elseif a.mods ~= b.mods then
            return a.mods < b.mods
        elseif a.key:len() ~= b.key:len() then
            return a.key:len() < b.key:len()
        elseif a.key:lower() ~= b.key:lower() then
            return a.key:lower() < b.key:lower()
        else
            return a.key > b.key  -- only case differs, lowercase first
        end
    end)

    -- key/subject pre/post formatting for terminal/ass.
    -- key/subject alignment uses spaces (with mono font if ass)
    -- word-wrapping is disabled for ass, or cut at 79 for the terminal
    local LTR = string.char(0xE2, 0x80, 0x8E)  -- U+200E Left To Right mark
    local term = not o.use_ass
    local kpre = term and "" or format("{\\q2\\fn%s}%s", o.font_mono, LTR)
    local kpost = term and " " or format(" {\\fn%s}", o.font)
    local spre = term and kspaces .. "   "
                       or format("{\\q2\\fn%s}%s   {\\fn%s}{\\fs%d\\u1}",
                                 o.font_mono, kspaces, o.font, 1.3*font_size)
    local spost = term and "" or format("{\\u0\\fs%d}%s", font_size, text_style())

    -- create the display lines
    local info_lines = get_gesture_info_lines()
    if #ordered > 0 then
        append(info_lines, "", {prefix=label("Active Key Bindings"), indent="", nl=o.nl .. o.nl})
    end
    local subject = nil
    for _, bind in ipairs(ordered) do
        if bind.subject ~= subject then  -- new subject (title)
            subject = bind.subject
            append(info_lines, "", {})
            local script_name = subject:match("^script: (.+)$")
            local heading = script_name and format(tr("script: %s"), script_name) or subject
            append(info_lines, "", { prefix = spre .. no_ASS(heading) .. spost })
        end
        if bind.comment then
            bind.cmd = bind.cmd .. "  # " .. bind.comment
        end
        append(info_lines, bind.cmd, { prefix = kpre .. no_ASS(align_right(bind.key)) .. kpost })
    end
    return info_lines
end

local function append_general_perfdata(s)
    for i, data in ipairs(mp.get_property_native("perf-info") or {}) do
        append(s, data.text or data.value, {prefix="["..tostring(i).."] "..data.name..":"})

        if o.plot_perfdata and o.use_ass and data.value then
            local buf = perf_buffers[data.name]
            if not buf then
                buf = {0, pos = 1, len = 50, max = 0}
                perf_buffers[data.name] = buf
            end
            graph_add_value(buf, data.value)
            s[#s] = s[#s] .. generate_graph(buf, buf.pos, buf.len, buf.max, nil, 0.8, 1)
        end
    end
end

local function append_display_sync(s)
    if not mp.get_property_bool("display-sync-active", false) then
        return
    end

    local vspeed = append_property(s, "video-speed-correction", {prefix="DS:"})
    if vspeed then
        append_property(s, "audio-speed-correction",
                        {prefix="/", nl="", indent=" ", prefix_sep=" ", no_prefix_markup=true})
    else
        append_property(s, "audio-speed-correction",
                        {prefix="DS:" .. o.prefix_sep .. " - / ", prefix_sep=""})
    end

    append_property(s, "mistimed-frame-count", {prefix=label("Mistimed:"), nl="",
                                                indent=o.prefix_sep .. o.prefix_sep})
    append_property(s, "vo-delayed-frame-count", {prefix=label("Delayed:"), nl="",
                                                  indent=o.prefix_sep .. o.prefix_sep})

    local vr = append_property(s, "vsync-ratio", {prefix=label("VSync Ratio:")})
    append_property(s, "vsync-jitter", {prefix=label("VSync Jitter:"),
                        nl=vr and "" or o.nl,
                        indent=vr and o.prefix_sep .. o.prefix_sep})
end


local function append_filters(s, prop, prefix)
    local length = 0
    local filters = {}

    for _,f in ipairs(mp.get_property_native(prop, {})) do
        local n = f.name
        if f.enabled ~= nil and not f.enabled then
            n = n .. " " .. tr("(disabled)")
        end

        if f.label ~= nil then
            n = "@" .. f.label .. ": " .. n
        end

        local p = {}
        for _,key in ipairs(sorted_keys(f.params)) do
            p[#p+1] = key .. "=" .. f.params[key]
        end
        if #p > 0 then
            p = " [" .. table.concat(p, " ") .. "]"
        else
            p = ""
        end

        length = length + n:len() + p:len()
        filters[#filters+1] = no_ASS(n) .. it(no_ASS(p))
    end

    if #filters > 0 then
        local ret
        if length < o.filter_params_max_length then
            ret = table.concat(filters, ", ")
        else
            local sep = o.nl .. o.indent .. o.indent
            ret = sep .. table.concat(filters, sep)
        end
        s[#s+1] = o.nl .. o.indent .. bold(prefix) .. o.prefix_sep .. ret
    end
end


local function add_header(s)
    s[#s+1] = text_style()
end


local function add_file(s, print_cache, print_tags)
    append(s, "", {prefix=label("File:"), nl="", indent=""})
    append_property(s, "filename", {prefix_sep="", nl="", indent=""})
    if mp.get_property_osd("filename") ~= mp.get_property_osd("media-title") then
        append_property(s, "media-title", {prefix=label("Title:")})
    end

    if print_tags then
        append_property(s, "duration", {prefix=label("Duration:")})
        local tags = mp.get_property_native("display-tags")
        local tags_displayed = 0
        for _, tag in ipairs(tags) do
            local value = mp.get_property("metadata/by-key/" .. tag)
            if tag ~= "Title" and tags_displayed < o.file_tag_max_count
               and value and value:len() < o.file_tag_max_length then
                append(s, value, {prefix=string.gsub(tag, "_", " ") .. ":"})
                tags_displayed = tags_displayed + 1
            end
        end
    end

    local editions = mp.get_property_number("editions")
    local edition = mp.get_property_number("current-edition")
    local ed_cond = (edition and editions > 1)
    if ed_cond then
        append_property(s, "edition-list/" .. tostring(edition) .. "/title",
                       {prefix=label("Edition:")})
        append_property(s, "edition-list/count",
                        {prefix="(" .. tostring(edition + 1) .. "/", suffix=")", nl="",
                         indent=" ", prefix_sep=" ", no_prefix_markup=true})
    end

    local ch_index = mp.get_property_number("chapter")
    if ch_index and ch_index >= 0 then
        append_property(s, "chapter-list/" .. tostring(ch_index) .. "/title", {prefix=label("Chapter:"),
                        nl=ed_cond and "" or o.nl})
        append_property(s, "chapter-list/count",
                        {prefix="(" .. tostring(ch_index + 1) .. " /", suffix=")", nl="",
                         indent=" ", prefix_sep=" ", no_prefix_markup=true})
    end

    local fs = append_property(s, "file-size", {prefix=label("Size:")})
    append_property(s, "file-format", {prefix=label("Format/Protocol:"),
                                       nl=fs and "" or o.nl,
                                       indent=fs and o.prefix_sep .. o.prefix_sep})

    if not print_cache then
        return
    end

    local demuxer_cache = mp.get_property_native("demuxer-cache-state", {})
    if demuxer_cache["fw-bytes"] then
        demuxer_cache = demuxer_cache["fw-bytes"] -- returns bytes
    else
        demuxer_cache = 0
    end
    local demuxer_secs = mp.get_property_number("demuxer-cache-duration", 0)
    if demuxer_cache + demuxer_secs > 0 then
        append(s, utils.format_bytes_humanized(demuxer_cache), {prefix=label("Total Cache:")})
        append(s, format("%.1f", demuxer_secs), {prefix="(", suffix=" s)", nl="",
               no_prefix_markup=true, prefix_sep="", indent=o.prefix_sep})
    end
end


local function crop_noop(w, h, r)
    return r["crop-x"] == 0 and r["crop-y"] == 0 and
           r["crop-w"] == w and r["crop-h"] == h
end


local function crop_equal(r, ro)
    return r["crop-x"] == ro["crop-x"] and r["crop-y"] == ro["crop-y"] and
           r["crop-w"] == ro["crop-w"] and r["crop-h"] == ro["crop-h"]
end


local function append_resolution(s, r, prefix, w_prop, h_prop, video_res)
    if not r then
        return
    end
    w_prop = w_prop or "w"
    h_prop = h_prop or "h"
    if append(s, r[w_prop], {prefix=prefix}) then
        append(s, r[h_prop], {prefix="x", nl="", indent=" ", prefix_sep=" ",
                           no_prefix_markup=true})
        if r["aspect"] ~= nil and not video_res then
            append(s, format("%.2f:1", r["aspect"]), {prefix="", nl="", indent="",
                                                      no_prefix_markup=true})
            append(s, r["aspect-name"], {prefix="(", suffix=")", nl="", indent=" ",
                                         prefix_sep="", no_prefix_markup=true})
        end
        if r["sar"] ~= nil and video_res then
            append(s, format("%.2f:1", r["sar"]), {prefix="", nl="", indent="",
                                                      no_prefix_markup=true})
            append(s, r["sar-name"], {prefix="(", suffix=")", nl="", indent=" ",
                                         prefix_sep="", no_prefix_markup=true})
        end
        if r["s"] then
            append(s, format("%.2f", r["s"]), {prefix="(", suffix="x)", nl="",
                                               indent=o.prefix_sep, prefix_sep="",
                                               no_prefix_markup=true})
        end
        -- We can skip crop if it is the same as video decoded resolution
        if r["crop-w"] and (not video_res or
                            not crop_noop(r[w_prop], r[h_prop], r)) then
            append(s, format("[x: %d, y: %d, w: %d, h: %d]",
                            r["crop-x"], r["crop-y"], r["crop-w"], r["crop-h"]),
                            {prefix="", nl="", indent="", no_prefix_markup=true})
        end
    end
end


local function pq_eotf(x)
    if not x then
        return x;
    end

    local PQ_M1 = 2610.0 / 4096 * 1.0 / 4
    local PQ_M2 = 2523.0 / 4096 * 128
    local PQ_C1 = 3424.0 / 4096
    local PQ_C2 = 2413.0 / 4096 * 32
    local PQ_C3 = 2392.0 / 4096 * 32

    x = x ^ (1.0 / PQ_M2)
    x = max(x - PQ_C1, 0.0) / (PQ_C2 - PQ_C3 * x)
    x = x ^ (1.0 / PQ_M1)
    x = x * 10000.0

    return x
end


local function append_hdr(s, hdr, video_out)
    if not hdr then
        return
    end

    local function has(val, target)
        return val and math.abs(val - target) > 1e-4
    end

    -- If we are printing video out parameters it is just display, not mastering
    local display_prefix = video_out and label("Display:") or label("Mastering display:")

    local indent = ""
    local has_dml = has(hdr["min-luma"], 0.203) or has(hdr["max-luma"], 203)
    local has_cll = hdr["max-cll"] and hdr["max-cll"] > 0
    local has_fall = hdr["max-fall"] and hdr["max-fall"] > 0

    if has_dml or has_cll or has_fall then
        append(s, "", {prefix=video_out and "" or "HDR10:", prefix_sep=video_out and "" or nil})
        if has_dml then
            -- libplacebo uses close to zero values as "defined zero"
            hdr["min-luma"] = hdr["min-luma"] <= 1e-6 and 0 or hdr["min-luma"]
            append(s, format("%.2g / %.0f", hdr["min-luma"], hdr["max-luma"]),
                {prefix=display_prefix, suffix=" cd/m²", nl="", indent=indent})
            indent = o.prefix_sep .. o.prefix_sep
        end
        if has_cll then
            append(s, string.format("%.0f", hdr["max-cll"]), {prefix="MaxCLL:",
                                    suffix=" cd/m²", nl="", indent=indent})
            indent = o.prefix_sep .. o.prefix_sep
        end
        if has_fall then
            append(s, hdr["max-fall"], {prefix="MaxFALL:", suffix=" cd/m²", nl="",
                                        indent=indent})
        end
    end

    indent = o.prefix_sep .. o.prefix_sep

    if hdr["scene-max-r"] or hdr["scene-max-g"] or
       hdr["scene-max-b"] or hdr["scene-avg"] then
        append(s, "", {prefix="HDR10+:"})
        append(s, format("%.1f / %.1f / %.1f", hdr["scene-max-r"] or 0,
                         hdr["scene-max-g"] or 0, hdr["scene-max-b"] or 0),
               {prefix="MaxRGB:", suffix=" cd/m²", nl="", indent=""})
        append(s, format("%.1f", hdr["scene-avg"] or 0),
               {prefix=label("Avg:"), suffix=" cd/m²", nl="", indent=indent})
    end

    if hdr["max-pq-y"] and hdr["avg-pq-y"] then
        append(s, "", {prefix="PQ(Y):"})
        append(s, format("%.2f cd/m² (%.2f%% PQ)", pq_eotf(hdr["max-pq-y"]),
                         hdr["max-pq-y"] * 100), {prefix=label("Max:"), nl="",
                         indent=""})
        append(s, format("%.2f cd/m² (%.2f%% PQ)", pq_eotf(hdr["avg-pq-y"]),
                         hdr["avg-pq-y"] * 100), {prefix=label("Avg:"), nl="",
                         indent=indent})
    end
end


local function append_img_params(s, r, ro, format_prefix)
    if not r then
        return
    end

    append_resolution(s, r, label("Resolution:"), "w", "h", true)
    if ro and (r["w"] ~= ro["dw"] or r["h"] ~= ro["dh"]) then
        if ro["crop-w"] and (crop_noop(r["w"], r["h"], ro) or crop_equal(r, ro)) then
            ro["crop-w"] = nil
        end
        append_resolution(s, ro, label("Output Resolution:"), "dw", "dh")
    end

    local indent = o.prefix_sep .. o.prefix_sep
    r = ro or r

    local pixel_format = r["hw-pixelformat"] or r["pixelformat"]
    append(s, pixel_format, {prefix=format_prefix and label(format_prefix) or label("Format:")})
    append(s, r["colorlevels"], {prefix=label("Levels:"), nl="", indent=indent})
    if r["chroma-location"] and r["chroma-location"] ~= "unknown" then
        append(s, r["chroma-location"], {prefix=label("Chroma Loc:"), nl="", indent=indent})
    end

    -- Group these together to save vertical space
    append(s, r["colormatrix"], {prefix=label("Colormatrix:")})
    if r["prim-red-x"] or r["prim-red-y"] or
       r["prim-green-x"] or r["prim-green-y"] or
       r["prim-blue-x"] or r["prim-blue-y"] or
       r["prim-white-x"] or r["prim-white-y"] then
        append(s, string.format("[%.3f %.3f, %.3f %.3f, %.3f %.3f, %.3f %.3f]",
                                r["prim-red-x"] or 0, r["prim-red-y"] or 0,
                                r["prim-green-x"] or 0, r["prim-green-y"] or 0,
                                r["prim-blue-x"] or 0, r["prim-blue-y"] or 0,
                                r["prim-white-x"] or 0, r["prim-white-y"] or 0),
            {prefix=label("Primaries:"), nl="", indent=indent})
        append(s, r["primaries"], {prefix=label("in"), nl="", indent=" ", prefix_sep=" ",
                                   no_prefix_markup=true})
    else
        append(s, r["primaries"], {prefix=label("Primaries:"), nl="", indent=indent})
    end
    append(s, r["gamma"], {prefix=label("Transfer:"), nl="", indent=indent})
end


local function append_fps(s, prop, eprop)
    local fps = mp.get_property_osd(prop)
    local efps = mp.get_property_osd(eprop)
    local single = eprop == "" or (fps ~= "" and efps ~= "" and fps == efps)
    local unit = prop == "display-fps" and " Hz" or " fps"
    local suffix = single and "" or " " .. label("(specified)")
    local esuffix = single and "" or " " .. label("(estimated)")
    local prefix = prop == "display-fps" and label("Refresh Rate:") or label("Frame Rate:")
    local nl = o.nl
    local indent = o.indent

    if fps ~= "" and append(s, fps, {prefix=prefix, suffix=unit .. suffix}) then
        prefix = ""
        nl = ""
        indent = ""
    end

    if not single and efps ~= "" then
        append(s, efps,
               {prefix=prefix, suffix=unit .. esuffix, nl=nl, indent=indent})
    end
end


local function add_video_out(s)
    local vo = mp.get_property_native("current-vo")
    if not vo then
        return
    end

    append(s, "", {prefix=label("Display:"), nl=o.nl .. o.nl, indent=""})
    append(s, vo, {prefix_sep="", nl="", indent=""})

    append_property(s, "display-names", {prefix_sep="", prefix="(", suffix=")",
                    no_prefix_markup=true, nl="", indent=" "}, nil, true)
    append(s, mp.get_property_native("current-gpu-context"),
           {prefix=label("Context:"), nl="", indent=o.prefix_sep .. o.prefix_sep})
    local av = append_sync(s, "avsync", {prefix="A-V:"})
    append_sync(s, "vo-presentation-delay", {prefix=label("Presentation:"), nl=av and "" or o.nl,
                                             indent=av and o.prefix_sep .. o.prefix_sep})
    append_fps(s, "display-fps", "estimated-display-fps")
    if append_property(s, "decoder-frame-drop-count",
                       {prefix=label("Dropped Frames:"), suffix=" " .. label("(decoder)")}) then
        append_property(s, "frame-drop-count", {suffix=" " .. label("(output)"), nl="", indent=""})
    end
    append_display_sync(s)
    append_perfdata(nil, s, false)

    if mp.get_property_native("deinterlace-active") then
        append_property(s, "deinterlace", {prefix=label("Deinterlacing:")})
    end

    local scale = nil
    if not mp.get_property_native("fullscreen") then
        scale = get_property_cached("current-window-scale")
    end

    local od = mp.get_property_native("osd-dimensions")
    local rt = mp.get_property_native("video-target-params")
    local r = rt or {}

    -- Add window scale
    r["s"] = scale
    r["crop-x"] = od["ml"]
    r["crop-y"] = od["mt"]
    r["crop-w"] = od["w"] - od["ml"] - od["mr"]
    r["crop-h"] = od["h"] - od["mt"] - od["mb"]

    if not rt then
        r["w"] = r["crop-w"]
        r["h"] = r["crop-h"]
        append_resolution(s, r, label("Resolution:"), "w", "h", true)
        return
    end

    append_img_params(s, r, nil, "Render Target:")
    append_hdr(s, r, true)
end


local function append_dolby_vision(s, track)
    if not track then
        return
    end
    local profile = track["dolby-vision-profile"]
    local source = track["source-dolby-vision-profile"] or profile
    local fel = mp.get_property_native("dolby-vision-fel-info")
    local p81 = mp.get_property_native("dolby-vision-fel-p81-active")
    if not source and not fel then
        return
    end

    local route
    if fel then
        route = "P7 FEL · Dual MediaCodec + Vulkan"
    elseif track["dolby-vision-hdr10plus-conversion"] then
        route = format("P%s → HDR10+ conversion", source == 8 and "8.1" or tostring(source or "?"))
    elseif p81 or (source == 7 and profile == 8) then
        route = "P7 → P8.1"
    elseif source == 7 and not profile then
        route = "P7 → HDR10 (BL)"
    else
        route = format("P%d", source)
        if track.decoder and mp.get_property_native("vo-configured") and
            mp.get_property("current-vo") == "mediacodec_embed" then
            route = route .. " Native (MediaCodec)"
        end
    end
    append(s, route, {prefix=label("Dolby Vision:")})
    local fallback = p81 and tr("Waiting for a matching enhancement frame") or
                     mp.get_property("dolby-vision-fel-fallback-reason")
    if fallback and source == 7 and not fel then
        append(s, fallback, {prefix=label("FEL Fallback:")})
    end
    if fel then
        append(s, fel["bl-decoder"], {prefix=label("BL Decoder:")})
        append(s, fel["el-decoder"], {prefix=label("EL Decoder:")})
        append(s, fel["rendered-frames"], {prefix=label("FEL Frames:")})
    end
end


local function append_decoder_output(s)
    local params = mp.get_property_native("video-dec-params")
    if not params then
        return
    end
    local fields = {}
    for _, value in ipairs({params["hw-pixelformat"] or params["pixelformat"] or "",
                            params.primaries or "", params.gamma or "", params.colorlevels or ""}) do
        if value ~= "" and value ~= "unknown" then
            fields[#fields + 1] = value
        end
    end
    if #fields > 0 then
        append(s, table.concat(fields, " / "), {prefix=label("Decoder Output:")})
    end
end


local function append_decoder(s, track)
    if track then
        append(s, track["decoder-component"] or track["decoder"], {prefix=label("Decoder:")})
    end
end


-- GPU utilization comes only from readable kernel counters. Render-pass time
-- is not a utilization percentage, and unavailable data must not be shown.
-- KGSL exposes a busy/total snapshot (the driver periodically resets it).
local gpu_nodes = {
    {"/sys/class/kgsl/kgsl-3d0/gpubusy", "ratio"},
    {"/sys/class/kgsl/kgsl-3d0/gpu_busy_percentage", "percent"},
    {"/sys/class/misc/mali0/device/utilisation", "percent"},
    {"/sys/class/devfreq/gpufreq/load", "load"},
    {"/sys/class/devfreq/mali/load", "load"},
    {"/sys/kernel/gpu/gpu_busy", "percent"},
    {"/sys/class/drm/card0/device/gpu_busy_percent", "percent"},
}
local gpu_node, gpu_retry_at = nil, 0

local function parse_gpu_load(raw, kind)
    if type(raw) ~= "string" then return nil end
    if kind == "ratio" then
        local busy, total = raw:match("^%s*(%d+)%s+(%d+)%s*$")
        busy, total = tonumber(busy), tonumber(total)
        if busy and total and total > 0 and total < math.huge and busy <= total then
            return busy / total * 100
        end
        return nil
    end
    local value = raw:match("^%s*(%d+%.?%d*)%s*%%?%s*$")
    if not value and kind == "load" then
        -- Some devfreq drivers append the clock, e.g. 45@800000000Hz.
        value = raw:match("^%s*(%d+%.?%d*)%s*@%s*%d+%s*Hz%s*$")
    end
    value = tonumber(value)
    if value and value >= 0 and value <= 100 then return value end
    return nil
end

local function read_gpu_load(node)
    local file = io.open(node[1], "r")
    if not file then return nil end
    local raw = file:read("*l")
    file:close()
    return parse_gpu_load(raw, node[2])
end

local function read_gpu_usage()
    if gpu_node then
        local value = read_gpu_load(gpu_node)
        if value ~= nil then return value end
        -- Do not retain stale values if access disappears or the GPU sleeps.
        gpu_node = nil
        gpu_retry_at = 0
    end

    local now = mp.get_time()
    if now < gpu_retry_at then return nil end
    gpu_retry_at = now + 10

    local function probe(node)
        local value = read_gpu_load(node)
        if value ~= nil then
            gpu_node = node
            return value
        end
    end
    for _, node in ipairs(gpu_nodes) do
        local value = probe(node)
        if value ~= nil then return value end
    end

    -- Vendor devfreq devices often have address-prefixed GPU directory names.
    for _, name in ipairs(utils.readdir("/sys/class/devfreq", "dirs") or {}) do
        local lower = name:lower()
        if lower:find("gpu", 1, true) or lower:find("mali", 1, true)
                or lower:find("kgsl", 1, true) then
            local value = probe({"/sys/class/devfreq/" .. name .. "/load", "load"})
            if value ~= nil then return value end
        end
    end
    return nil
end

local function append_gpu(s)
    -- Only sample during page-one rendering; no background timer or shell calls.
    local value = read_gpu_usage()
    if value ~= nil then
        append(s, format("%d%%", math.floor(value + 0.5)), {prefix=label("GPU load:")})
    end
end

local function add_video(s)
    local r = mp.get_property_native("video-params")
    local ro = mp.get_property_native("video-out-params")
    -- in case of e.g. lavfi-complex there can be no input video, only output
    if not r then
        r = ro
    end
    if not r then
        return
    end

    local track = mp.get_property_native("current-tracks/video")
    local track_type = (track and track.image) and label("Image:") or label("Video:")
    append(s, "", {prefix=track_type, nl=o.nl .. o.nl, indent=""})
    if track and append(s, track["codec-desc"], {prefix_sep="", nl="", indent=""}) then
        append(s, track["codec-profile"], {prefix="[", nl="", indent=" ", prefix_sep="",
               no_prefix_markup=true, suffix="]"})
        append_property(s, "hwdec-current", {prefix="HW:", nl="",
                        indent=o.prefix_sep .. o.prefix_sep,
                        no_prefix_markup=false, suffix=""}, {no=true, [""]=true}, true)
    end
    append_decoder(s, track)
    append_dolby_vision(s, track)
    append_decoder_output(s)
    local has_prefix = false
    if o.show_frame_info then
        if append_property(s, "estimated-frame-number", {prefix=label("Frame:")}) then
            append_property(s, "estimated-frame-count", {indent=" / ", nl="",
                                                        prefix_sep=""})
            has_prefix = true
        end
        local frame_info = mp.get_property_native("video-frame-info")
        if frame_info and frame_info["picture-type"] then
            local attrs = has_prefix and {prefix="(", suffix=")", indent=" ", nl="",
                                          prefix_sep="", no_prefix_markup=true}
                                      or {prefix=label("Picture Type:")}
            append(s, frame_info["picture-type"], attrs)
            has_prefix = true
        end
        if frame_info and frame_info["interlaced"] then
            local attrs = has_prefix and {indent=" ", nl="", prefix_sep=""}
                                      or {prefix=label("Picture Type:")}
            append(s, tr("Interlaced"), attrs)
        end

        local timecodes = {
            ["gop-timecode"] = "GOP",
            ["smpte-timecode"] = "SMPTE",
            ["estimated-smpte-timecode"] = tr("Estimated SMPTE"),
        }
        for prop, name in pairs(timecodes) do
            if frame_info and frame_info[prop] then
                local timecode = no_ASS(format(tr("%s Timecode:"), name))
                local attrs = has_prefix and {prefix=timecode,
                                              indent=o.prefix_sep .. o.prefix_sep, nl=""}
                                          or {prefix=timecode}
                append(s, frame_info[prop], attrs)
                break
            end
        end
    end

    if mp.get_property_native("current-tracks/video/image") == false then
        append_fps(s, "container-fps", "estimated-vf-fps")
    end
    append_img_params(s, r, ro)
    append_hdr(s, ro)
    append_property(s, "video-bitrate", {prefix=label("Bitrate:")})
    append_gpu(s)
    append_filters(s, "vf", label("Filters:"))
    return true
end


local motion_last

local function add_motion(s)
    local info = mp.get_property_native("motion-interpolation-info")
    if not info then
        motion_last = nil
        return
    end

    append(s, info.state, {prefix="MEMC:"})
    if info["target-fps"] > 0 then
        append(s, format(tr("target %d fps"), info["target-fps"]),
               {prefix="(", suffix=")", nl="", indent=" ", prefix_sep="",
                no_prefix_markup=true})
    end
    local last = motion_last
    motion_last = info["target-fps"] > 0 and info or nil
    if last and motion_last and info["epoch-ns"] == last["epoch-ns"] and
       info["timestamp-ns"] > last["timestamp-ns"] and
       info["swapchain-submissions"] >= last["swapchain-submissions"] and
       info["synthesis-submissions"] >= last["synthesis-submissions"] then
        local seconds = (info["timestamp-ns"] - last["timestamp-ns"]) / 1e9
        local submitted = info["swapchain-submissions"] - last["swapchain-submissions"]
        local synthesized = info["synthesis-submissions"] - last["synthesis-submissions"]
        append(s, format(tr("%.1f/s, synthesis %.1f/s"), submitted / seconds,
                         synthesized / seconds), {prefix=label("MEMC submissions:")})
    end
    if info["last-analysis-width"] and info["last-analysis-height"] and
       info["last-synthesis-width"] and info["last-synthesis-height"] then
        append(s, format("%dx%d ➜ %dx%d", info["last-analysis-width"],
                         info["last-analysis-height"], info["last-synthesis-width"],
                         info["last-synthesis-height"]), {prefix=label("Last motion resolution:")})
    end
end


local function add_audio(s)
    local r = mp.get_property_native("audio-params")
    local output = mp.get_property_native("audio-out-params")
    -- in case of e.g. lavfi-complex there can be no input audio, only output
    local ro = output or r
    r = r or ro
    if not r then
        return
    end

    local merge = function(rr, rro, prop)
        local a = rr[prop] or rro[prop]
        local b = rro[prop] or rr[prop]
        return (a == b or a == nil) and a or (a .. " ➜ " .. b)
    end

    append(s, "", {prefix=label("Audio:"), nl=o.nl .. o.nl, indent=""})
    local track = mp.get_property_native("current-tracks/audio")
    if track then
        append(s, track["codec-desc"], {prefix_sep="", nl="", indent=""})
        append(s, track["codec-profile"], {prefix="[", nl="", indent=" ", prefix_sep="",
               no_prefix_markup=true, suffix="]"})
    end
    append_property(s, "current-ao", {prefix="AO:", nl="",
                                      indent=o.prefix_sep .. o.prefix_sep})
    if output and output.format then
        local output_type = "PCM"
        if output.format:match("^spdif%-") then
            output_type = tr("Passthrough (IEC61937)")
        elseif output.format:match("^raw%-") then
            output_type = tr("Passthrough (raw)")
        elseif output.format == "dop" then
            output_type = tr("Passthrough (DoP)")
        elseif output.format == "dsd" then
            output_type = "DSD"
        end
        append(s, output_type, {prefix=label("Output:")})
        if mp.get_property_native("audio-passthrough-failed", false) then
            append(s, tr("Passthrough output initialization failed"), {prefix=label("Fallback:")})
        end
    end
    append_decoder(s, track)
    local dev = append_property(s, "audio-device", {prefix=label("Device:")})
    local ao_mute = mp.get_property_native("ao-mute") and " " .. label("(Muted)") or ""
    append_property(s, "ao-volume", {prefix=label("AO Volume:"), suffix="%" .. ao_mute,
                                     nl=dev and "" or o.nl,
                                     indent=dev and o.prefix_sep .. o.prefix_sep})
    if math.abs(mp.get_property_native("audio-delay")) > 1e-6 then
        append_property(s, "audio-delay", {prefix=label("A-V delay:")})
    end
    local cc = append(s, merge(r, ro, "channel-count"), {prefix=label("Channels:")})
    append(s, merge(r, ro, "format"), {prefix=label("Format:"), nl=cc and "" or o.nl,
                            indent=cc and o.prefix_sep .. o.prefix_sep})
    append(s, merge(r, ro, "samplerate"), {prefix=label("Sample Rate:"), suffix=" Hz"})
    append_property(s, "audio-bitrate", {prefix=label("Bitrate:")})
    append_filters(s, "af", label("Filters:"))
end


-- Determine whether ASS formatting shall/can be used and set formatting sequences
local function eval_ass_formatting(plain_text)
    o.use_ass = not plain_text and o.ass_formatting and has_vo_window()
    if o.use_ass then
        o.nl = o.ass_nl
        o.indent = o.ass_indent
        o.prefix_sep = o.ass_prefix_sep
        o.b1 = o.ass_b1
        o.b0 = o.ass_b0
        o.it1 = o.ass_it1
        o.it0 = o.ass_it0
    else
        o.nl = o.no_ass_nl
        o.indent = o.no_ass_indent
        o.prefix_sep = o.no_ass_prefix_sep
        o.b1 = o.no_ass_b1
        o.b0 = o.no_ass_b0
        o.it1 = o.no_ass_it1
        o.it0 = o.no_ass_it0
    end
end

-- split str into a table
-- example: local t = split(s, "\n")
-- plain: whether pat is a plain string (default false - pat is a pattern)
local function split(str, pat, plain)
    local init = 1
    local r, i, find, sub = {}, 1, string.find, string.sub
    repeat
        local f0, f1 = find(str, pat, init, plain)
        r[i], i = sub(str, init, f0 and f0 - 1), i+1
        init = f0 and f1 + 1
    until f0 == nil
    return r
end

-- Composes the output with header and scrollable content
-- Returns string of the finished page and the actually chosen offset
--
-- header      : table of the header where each entry is one line
-- content     : table of the content where each entry is one line
-- apply_scroll: scroll the content
local function finalize_page(header, content, apply_scroll, plain_text)
    local term_height = mp.get_property_native("term-size/h", 24)
    local from, to = 1, #content
    if apply_scroll then
        -- Up to 40 lines for libass because it can put a big performance toll on
        -- libass to process many lines which end up outside (below) the screen.
        -- In the terminal reduce height by 2 for the status line (can be more then one line)
        local max_content_lines = (o.use_ass and 40 or term_height - 2) - #header
        -- in the terminal the scrolling should stop once the last line is visible
        local max_offset = o.use_ass and #content or #content - max_content_lines + 1
        from = max(1, min((pages[curr_page].offset or 1), max_offset))
        to = min(#content, from + max_content_lines - 1)
        pages[curr_page].offset = from
    end
    local output = table.concat(header) .. table.concat(content, "", from, to)
    if not o.use_ass and o.term_clip and not plain_text then
        local clip = mp.get_property("term-clip-cc")
        local t = split(output, "\n", true)
        output = clip .. table.concat(t, "\n" .. clip)
    end
    return output, from
end

-- Returns an ASS string with "normal" stats
local function default_stats(_, plain_text)
    local stats = {}
    eval_ass_formatting(plain_text)
    add_header(stats)
    add_file(stats, true, false)
    add_video_out(stats)
    if not add_video(stats) then append_gpu(stats) end
    add_motion(stats)
    add_audio(stats)
    return finalize_page({}, stats, false, plain_text)
end

mp.add_key_binding(nil, "export-stats", function()
    local text = default_stats(nil, true):gsub("\027%[[%d;]*m", "")
    eval_ass_formatting()
    mp.set_property_native("user-data/stats", {text = text})
end)

-- Returns an ASS string with extended VO stats
local function vo_stats()
    local header, content = {}, {}
    add_header(header)
    append_perfdata(header, content, true)
    header = {table.concat(header)}
    return finalize_page(header, content, true)
end

local kbinfo_lines = nil
local function keybinding_info(after_scroll, bindlist)
    local header = {}
    local page = pages[o.key_page_4]
    add_header(header)
    local prefix = bindlist and label(page.desc) or label(page.desc) .. ":" .. scroll_hint(true)
    append(header, "", {prefix=prefix, nl="", indent=""})
    header = {table.concat(header)}

    if not kbinfo_lines or not after_scroll then
        kbinfo_lines = get_kbinfo_lines()
    end

    return finalize_page(header, kbinfo_lines, not bindlist)
end

local function float2rational(x)
    local max_den = 100000
    local m00, m01, m10, m11 = 1, 0, 0, 1
    local a = math.floor(x)
    local frac = x - a
    while m10 * a + m11 <= max_den do
        local temp = m00 * a + m01
        m01 = m00
        m00 = temp
        temp = m10 * a + m11
        m11 = m10
        m10 = temp

        if frac == 0 then
            break
        end

        x = 1 / frac
        a = math.floor(x)
        frac = x - a
    end
    return m00, m10
end

local function add_track(c, t, i)
    if not t then
        return
    end

    local types = {video = "Video:", audio = "Audio:", sub = "Subtitles:"}
    local type = t.image and "Image:" or types[t.type] or (t.type .. ":")
    append(c, "", {prefix=label(type), nl=o.nl .. o.nl, indent=""})
    append(c, t["title"], {prefix_sep="", nl="", indent=""})
    append(c, t["id"], {prefix="ID:"})
    append(c, t["src-id"], {prefix=label("Demuxer ID:"), nl="", indent=o.prefix_sep .. o.prefix_sep})
    append(c, t["program-id"], {prefix=label("Program ID:"), nl="", indent=o.prefix_sep .. o.prefix_sep})
    append(c, t["ff-index"], {prefix=label("FFmpeg Index:"), nl="", indent=o.prefix_sep .. o.prefix_sep})
    append(c, t["external-filename"], {prefix=label("File:")})
    append(c, "", {prefix=label("Flags:")})
    local flags = {"default", "forced", "dependent", "visual-impaired",
                   "hearing-impaired", "original", "commentary", "image",
                   "albumart", "external"}
    local any = false
    for _, flag in ipairs(flags) do
        if t[flag] then
            append(c, tr(flag), {prefix=any and ", " or "", nl="", indent="", prefix_sep=""})
            any = true
        end
    end
    if not any then
        table.remove(c)
    end
    if append(c, t["codec-desc"], {prefix=label("Codec:")}) then
        append(c, t["codec-profile"], {prefix="[", nl="", indent=" ", prefix_sep="",
               no_prefix_markup=true, suffix="]"})
        if t["codec"] ~= t["decoder"] then
            append(c, t["decoder"], {prefix="[", nl="", indent=" ", prefix_sep="",
                   no_prefix_markup=true, suffix="]"})
        end
    end
    append(c, t["lang"], {prefix=label("Language:")})
    append(c, t["demux-channel-count"], {prefix=label("Channels:")})
    append(c, t["demux-channels"], {prefix=label("Channel Layout:")})
    append(c, t["demux-samplerate"], {prefix=label("Sample Rate:"), suffix=" Hz"})
    local function B(b) return b and string.format("%.2f", b / 1024) end
    local bitrate = append(c, B(t["demux-bitrate"]), {prefix=label("Bitrate:"), suffix=" kbps"})
    append(c, B(t["hls-bitrate"]), {prefix=label("HLS Bitrate:"), suffix=" kbps",
                                    nl=bitrate and "" or o.nl,
                                    indent=bitrate and o.prefix_sep .. o.prefix_sep})
    append_resolution(c, {w=t["demux-w"], h=t["demux-h"], ["crop-x"]=t["demux-crop-x"],
                          ["crop-y"]=t["demux-crop-y"], ["crop-w"]=t["demux-crop-w"],
                          ["crop-h"]=t["demux-crop-h"]}, tr("Resolution:"))
    if not t["image"] and t["demux-fps"] then
        append_fps(c, "track-list/" .. i .. "/demux-fps", "")
    end
    append(c, t["format-name"], {prefix=label("Format:")})
    append(c, t["demux-rotation"], {prefix=label("Rotation:")})
    if t["demux-par"] then
        local num, den = float2rational(t["demux-par"])
        append(c, string.format("%d:%d", num, den), {prefix=label("Pixel Aspect Ratio:")})
    end
    local track_rg = t["replaygain-track-peak"] ~= nil or t["replaygain-track-gain"] ~= nil
    local album_rg = t["replaygain-album-peak"] ~= nil or t["replaygain-album-gain"] ~= nil
    if track_rg or album_rg then
        append(c, "", {prefix=label("Replay Gain:")})
    end
    if track_rg then
        append(c, "", {prefix=label("Track:"), indent=o.indent .. o.prefix_sep, prefix_sep=""})
        append(c, t["replaygain-track-gain"], {prefix=label("Gain:"), suffix=" dB",
                                               nl="", indent=o.prefix_sep})
        append(c, t["replaygain-track-peak"], {prefix=label("Peak:"), suffix=" dB",
                                               nl="", indent=o.prefix_sep})
    end
    if album_rg then
        append(c, "", {prefix=label("Album:"), indent=o.indent .. o.prefix_sep, prefix_sep=""})
        append(c, t["replaygain-album-gain"], {prefix=label("Gain:"), suffix=" dB",
                                               nl="", indent=o.prefix_sep})
        append(c, t["replaygain-album-peak"], {prefix=label("Peak:"), suffix=" dB",
                                               nl="", indent=o.prefix_sep})
    end
    if t["dolby-vision-profile"] or t["dolby-vision-level"] then
        append(c, "", {prefix=label("Dolby Vision:")})
        append(c, t["dolby-vision-profile"], {prefix=label("Profile:"), nl="", indent=""})
        append(c, t["dolby-vision-level"], {prefix=label("Level:"), nl="",
                                            indent=t["dolby-vision-profile"] and
                                            o.prefix_sep .. o.prefix_sep or ""})
    end
end

local function track_info()
    local h, c = {}, {}
    add_header(h)
    local desc = label(pages[o.key_page_5].desc)
    append(h, "", {prefix=format("%s:%s", desc, scroll_hint()), nl="", indent=""})
    h = {table.concat(h)}
    table.insert(c, o.nl .. o.nl)
    add_file(c, false, true)
    for i, track in ipairs(mp.get_property_native("track-list")) do
        if track['selected'] or not o.track_info_selected_only then
            add_track(c, track, i - 1)
        end
    end
    return finalize_page(h, c, true)
end

local function perf_stats()
    local header, content = {}, {}
    add_header(header)
    local page = pages[o.key_page_0]
    append(header, "", {prefix=format("%s:%s", label(page.desc), scroll_hint()), nl="", indent=""})
    append_general_perfdata(content)
    header = {table.concat(header)}
    return finalize_page(header, content, true)
end

local function opt_time(t)
    if type(t) == type(1.1) then
        return mp.format_time(t)
    end
    return "?"
end

-- Returns an ASS string with stats about the demuxer cache etc.
local function cache_stats()
    local stats = {}

    add_header(stats)
    append(stats, "", {prefix=label("Cache Info:"), nl="", indent=""})

    local info = mp.get_property_native("demuxer-cache-state")
    if info == nil then
        append(stats, tr("Unavailable."), {})
        return finalize_page({}, stats, false)
    end

    local a = info["reader-pts"]
    local b = info["cache-end"]

    append(stats, opt_time(a) .. " - " .. opt_time(b), {prefix = label("Packet Queue:")})

    local r = nil
    if a ~= nil and b ~= nil then
        r = b - a
    end

    local r_graph = nil
    if not display_timer.oneshot and o.use_ass and o.plot_cache then
        r_graph = generate_graph(cache_ahead_buf, cache_ahead_buf.pos,
                                 cache_ahead_buf.len, cache_ahead_buf.max,
                                 nil, 0.8, 1)
        r_graph = o.prefix_sep .. r_graph
    end
    append(stats, opt_time(r), {prefix = label("Readahead:"), suffix = r_graph})

    -- These states are not necessarily exclusive. They're about potentially
    -- separate mechanisms, whose states may be decoupled.
    local state = tr("reading")
    local seek_ts = info["debug-seeking"]
    if seek_ts ~= nil then
        state = format(tr("seeking (to %s)"), mp.format_time(seek_ts))
    elseif info["eof"] == true then
        state = tr("eof")
    elseif info["underrun"] then
        state = tr("underrun")
    elseif info["idle"]  == true then
        state = tr("inactive")
    end
    append(stats, state, {prefix = label("State:")})

    local speed = info["raw-input-rate"] or 0
    local speed_graph = nil
    if not display_timer.oneshot and o.use_ass and o.plot_cache then
        speed_graph = generate_graph(cache_speed_buf, cache_speed_buf.pos,
                                     cache_speed_buf.len, cache_speed_buf.max,
                                     nil, 0.8, 1)
        speed_graph = o.prefix_sep .. speed_graph
    end
    append(stats, utils.format_bytes_humanized(speed) .. "/s", {prefix=label("Speed:"),
        suffix=speed_graph})

    append(stats, utils.format_bytes_humanized(info["total-bytes"]),
           {prefix = label("Total RAM:")})
    append(stats, utils.format_bytes_humanized(info["fw-bytes"]),
           {prefix = label("Forward RAM:")})

    local fc = info["file-cache-bytes"]
    if fc ~= nil then
        fc = utils.format_bytes_humanized(fc)
    else
        fc = tr("(disabled)")
    end
    append(stats, fc, {prefix = label("Disk Cache:")})

    append(stats, info["debug-low-level-seeks"], {prefix = label("Media Seeks:")})
    append(stats, info["debug-byte-level-seeks"], {prefix = label("Stream Seeks:")})

    append(stats, "", {prefix=label("Ranges:"), nl=o.nl .. o.nl, indent=""})

    append(stats, tr(info["bof-cached"] and "yes" or "no"),
           {prefix = label("Start Cached:")})
    append(stats, tr(info["eof-cached"] and "yes" or "no"),
           {prefix = label("End Cached:")})

    local ranges = info["seekable-ranges"] or {}
    for n, range in ipairs(ranges) do
        append(stats, mp.format_time(range["start"]) .. " - " ..
                      mp.format_time(range["end"]),
               {prefix = no_ASS(format(tr("Range %s:"), n))})
    end

    return finalize_page({}, stats, false)
end

-- With graphs the page is a list of overlay events, as their labels need fixed positions.
local function sync_stats()
    local stats = {}
    add_header(stats)
    append(stats, "", {prefix=label("Sync Info:"), nl="", indent=""})
    append_property(stats, "video-sync", {prefix=label("Video Sync:")})
    append_fps(stats, "display-fps", "estimated-display-fps")
    append_fps(stats, "container-fps", "estimated-vf-fps")

    local graphs = not display_timer.oneshot and o.use_ass
    local function mark(i)
        if not graphs then
            return ""
        end
        local size = font_size * 0.6
        return format("{\\rDefault\\bord0\\shad0\\1c&H%s&\\p1}m 0 0 l %f 0 %f %f 0 %f{\\p0}%s%s",
                      sync_marks[i].color, size, size, size, size, text_style(), o.prefix_sep)
    end
    if append_property(stats, "decoder-frame-drop-count",
                       {prefix=label("Dropped Frames:"), suffix=" " .. label("(decoder)"),
                        indent=o.indent .. mark(1)}) then
        append_property(stats, "frame-drop-count", {suffix=" " .. label("(output)"), nl="", indent=""})
    end
    local display_sync = mp.get_property_bool("display-sync-active", false)
    if display_sync then
        append_property(stats, "vo-delayed-frame-count",
                        {prefix=label("Delayed:"), nl="", indent=o.prefix_sep .. o.prefix_sep .. mark(2)})
        append_property(stats, "mistimed-frame-count",
                        {prefix=label("Mistimed:"), nl="", indent=o.prefix_sep .. o.prefix_sep .. mark(3)})
    end

    local values = {{"avsync", "A-V:"}, {"vo-presentation-delay", "Presentation:"}}
    if display_sync then
        values[#values+1] = {"video-speed-correction", "Video Speed:"}
        values[#values+1] = {"audio-speed-correction", "Audio Speed:"}
        values[#values+1] = {"vsync-ratio", "VSync Ratio:"}
        values[#values+1] = {"vsync-jitter", "VSync Jitter:"}
    end
    if not graphs then
        for _, value in ipairs(values) do
            append_sync(stats, value[1], {prefix=label(value[2])})
        end
        return finalize_page({}, stats, false)
    end

    local events = {}
    local osd_height = mp.get_property_number("osd-height", 0)
    local margin_scale = 288 / 720
    if not mp.get_property_native("osd-scale-by-window") and osd_height > 0 then
        margin_scale = 288 / osd_height
    end
    local x = max(font_size * 0.75, mp.get_property_number("osd-margin-x", 16) * margin_scale)
    local y = max(font_size * 0.75, (mp.get_property_number("osd-margin-y", 16) +
                                    mp.get_property_number("osd-margin-y-offset", 0)) * margin_scale)
    local top, width = y, font_size * 47.2
    local function line(str)
        events[#events+1] = format("{\\pos(%.2f,%.2f)}%s%s", x, y, text_style(), str)
        y = y + font_size
    end
    for i, str in ipairs(stats) do
        line(i == 1 and str or str:sub(#o.nl + 1))
    end
    local shown = {}
    for _, value in ipairs(values) do
        local title = {}
        if append_sync(title, value[1], {prefix=label(value[2]), indent=""}) then
            shown[#shown+1] = {value[1], title[1]:sub(#o.nl + 1)}
        end
    end
    for i, value in ipairs(shown) do
        local below = sync_graph(events, value[1], value[2], x, y, width, i == #shown)
        if below then
            y = below
        else
            line(o.indent .. value[2])
        end
    end
    -- With the box style every event gets a box that covers the events before
    -- it. Hide them and add an empty drawing below with the one box of the page.
    if mp.get_property("osd-border-style") == "background-box" then
        for i, event in ipairs(events) do
            events[i] = event .. "{\\4a&HFF&}"
        end
        table.insert(events, 1, format("{\\pos(%.2f,%.2f)\\bord0\\1a&HFF&\\p1}" ..
                                       "m 0 0 l %.2f 0 %.2f %.2f 0 %.2f{\\p0}",
                                       x, top, width, width, y - top, y - top))
    end
    return table.concat(events, "\n")
end

-- Record 1 sample of cache statistics.
local function record_cache_stats()
    local info = mp.get_property_native("demuxer-cache-state")
    if info == nil then
        return
    end

    local a = info["reader-pts"]
    local b = info["cache-end"]
    if a ~= nil and b ~= nil then
        graph_add_value(cache_ahead_buf, b - a)
    end

    graph_add_value(cache_speed_buf, info["raw-input-rate"] or 0)
end

cache_recorder_timer = mp.add_periodic_timer(0.25, record_cache_stats)
cache_recorder_timer:kill()

local function app_stats()
    local header, content = {}, {}
    eval_ass_formatting()
    add_header(header)
    append(header, "", {prefix=label("Time, Network & System") .. ":" .. scroll_hint(),
                        nl="", indent=""})
    append(content, "", {prefix=label("PLAYBACK & DECODER"),
                         indent=""})
    append_property(content, "media-title", {prefix=label("File:")})
    append(content, format("%s | %s | %s",
        mp.get_property("current-vo", "--"), mp.get_property("gpu-api", "--"),
        mp.get_property("gpu-context", "--")), {prefix=label("Renderer:")})
    append_property(content, "current-tracks/video/codec", {prefix=label("Video:")})
    append_property(content, "hwdec-current", {prefix=label("Decoder:")})
    append_property(content, "current-tracks/audio/codec", {prefix=label("Audio:")})
    append_property(content, "audio-out-params/format", {prefix=label("Audio output:")})
    append_property(content, "video-params/gamma", {prefix=label("Source transfer:")})
    append_property(content, "video-out-params/gamma", {prefix=label("Output transfer:")})
    append(content, android_stats.hdr_mode, {prefix=label("App HDR setting:")})
    add_motion(content)

    append(content, android_stats.clock or os.date("%H:%M"), {prefix=label("Time:")})
    append_property(content, "playback-time", {prefix=label("Position:")})
    append_property(content, "playtime-remaining", {prefix=label("Remaining:")})
    local speed = mp.get_property_number("cache-speed")
    if speed and speed >= 0 then
        append(content, utils.format_bytes_humanized(speed) .. "/s", {prefix=label("Network:")})
    end
    for _, section in ipairs(android_stats.sections or {}) do
        append(content, "", {prefix=no_ASS(section.title), indent="", nl=o.nl .. o.nl})
        for _, row in ipairs(section.rows) do
            append(content, row.value, {prefix=no_ASS(row.label) .. ":"})
        end
    end
    return finalize_page(header, content, true)
end

-- Current page and <page key>:<page function> mapping
curr_page = o.key_page_1
pages = {
    [o.key_page_1] = { idx = 1, f = default_stats, desc = "Default" },
    [o.key_page_2] = { idx = 2, f = vo_stats, desc = "Extended Frame Timings", scroll = true },
    [o.key_page_3] = { idx = 3, f = cache_stats, desc = "Cache Statistics" },
    [o.key_page_4] = { idx = 4, f = keybinding_info, desc = "Gestures & Key Bindings", scroll = true },
    [o.key_page_5] = { idx = 5, f = track_info, desc = "Tracks Info", scroll = true },
    [o.key_page_6] = { idx = 6, f = sync_stats, desc = "Sync Statistics", overlay = true },
    [o.key_page_7] = { idx = 7, f = app_stats, desc = "Time, Network & System", scroll = true },
    [o.key_page_0] = { idx = 0, f = perf_stats, desc = "Internal Performance Info", scroll = true },
}


local function record_sync(name, value)
    local samples = sync[name]
    sync.now = mp.get_time()
    samples.tail = samples.tail + 1
    samples.time[samples.tail] = sync.now
    samples.value[samples.tail] = value
    while samples.head < samples.tail and
          samples.time[samples.head + 1] <= sync.now - o.sync_window do
        samples.time[samples.head] = nil
        samples.value[samples.head] = nil
        samples.head = samples.head + 1
    end
end

local function clear_osd()
    if overlay then mp.set_osd_ass(0, 0, "") else mp.osd_message("", 0) end
end

local function clear_screen()
    clear_osd()
    stats_visible = false
    statistics_hidden()
end

-- Call the function for `page` and print it to OSD
local function print_page(page, after_scroll)
    if not before_page_render(pages[page].idx) then return end
    eval_ass_formatting()
    local to_overlay = o.persistent_overlay or pages[page].overlay and o.use_ass or false
    if to_overlay ~= overlay then
        -- Switching output channels is not hiding the statistics.
        clear_osd()
        overlay = to_overlay
    end
    -- the page functions assume we start in ass-enabled mode.
    -- that's true for mp.set_osd_ass, but not for mp.osd_message.
    local ass_content = pages[page].f(after_scroll)
    if overlay then
        mp.set_osd_ass(0, 0, ass_content)
    else
        mp.osd_message((o.use_ass and ass_start or "") .. ass_content,
                       display_timer.oneshot and o.duration or o.redraw_delay + 1)
    end
    stats_visible = true
end

local console_style = {font_size=24, border_size=1.65, scale_with_window="auto"}
local console_base_sizes = {}
local console_applied_sizes = {}

do
    local path = mp.find_config_file("script-opts/console.conf")
    if path then
        local file, err = io.open(path, "r")
        if file then
            for line in file:lines() do
                local key, value = line:gsub("\r$", ""):match("^([^#=]+)=(.*)$")
                if key and console_style[key] ~= nil then
                    if key == "scale_with_window" then
                        console_style[key] = value
                    elseif tonumber(value) then
                        console_style[key] = tonumber(value)
                    else
                        mp.msg.error("Invalid console " .. key .. ": " .. value)
                    end
                end
            end
            file:close()
        else
            mp.msg.error("Could not read console style: " .. tostring(err))
        end
    end
end

local function update_console_scale()
    local options = mp.get_property_native("options/script-opts", {})
    local mode = options["console-scale_with_window"] or console_style.scale_with_window
    local scaled = mode == "yes" or (mode == "auto" and mp.get_property_native("osd-scale-by-window"))
    local width = mp.get_property_native("osd-width", 0)
    local height = mp.get_property_native("osd-height", 0)
    local scale = scaled and width > 0 and height > width and width / height or 1
    local changes = {}
    for _, key in ipairs({"font_size", "border_size"}) do
        local configured = tonumber(options["console-" .. key]) or console_style[key]
        if console_applied_sizes[key] == nil or configured ~= console_applied_sizes[key] then
            console_base_sizes[key] = configured
        end
        local target = tonumber(format("%.6f", console_base_sizes[key] * scale))
        console_applied_sizes[key] = target
        if configured ~= target then
            changes[#changes + 1] = "console-" .. key .. "=" .. format("%.6f", target)
        end
    end
    if #changes > 0 then
        -- "add" parses pairs; "append" treats commas as part of a single value.
        local ok, err = mp.commandv("change-list", "script-opts", "add", table.concat(changes, ","))
        if not ok then
            console_applied_sizes = {}
            mp.msg.error("Could not resize the console: " .. tostring(err))
        end
    end
end

local function redraw_sync()
    if curr_page == o.key_page_6 then
        print_page(curr_page)
    end
end

update_scale = function ()
    local scale_with_video
    if o.vidscale == "auto" then
        scale_with_video = mp.get_property_native("osd-scale-by-window")
    else
        scale_with_video = o.vidscale == "yes"
    end

    -- Keep mpv's landscape sizing, but use the short edge instead of portrait height.
    local scale = 288 / 720
    local osd_width = mp.get_property_native("osd-width", 0)
    local osd_height = mp.get_property_native("osd-height", 0)
    if not scale_with_video and osd_height > 0 then
        scale = 288 / osd_height
    elseif osd_width > 0 and osd_height > osd_width then
        scale = scale * osd_width / osd_height
    end
    font_size = o.font_size * scale
    border_size = o.border_size * scale
    shadow_x_offset = o.shadow_x_offset * scale
    shadow_y_offset = o.shadow_y_offset * scale
    plot_bg_border_width = o.plot_bg_border_width * scale
    update_console_scale()
    if display_timer:is_enabled() then
        print_page(curr_page)
    end
end

local function scroll_delta(d)
    if display_timer.oneshot then display_timer:kill() ; display_timer:resume() end
    pages[curr_page].offset = (pages[curr_page].offset or 1) + d
    print_page(curr_page, true)
end
local function scroll_up() scroll_delta(-o.scroll_lines) end
local function scroll_down() scroll_delta(o.scroll_lines) end

local function reset_scroll_offsets()
    for _, page in pairs(pages) do
        page.offset = nil
    end
end
local function bind_scroll()
    if not scroll_bound then
        mp.add_forced_key_binding(o.key_scroll_up, "__forced_" .. o.key_scroll_up,
                                  scroll_up, {repeatable=true})
        mp.add_forced_key_binding(o.key_scroll_down, "__forced_" .. o.key_scroll_down,
                                  scroll_down, {repeatable=true})
        scroll_bound = true
    end
end
local function unbind_scroll()
    if scroll_bound then
        mp.remove_key_binding("__forced_"..o.key_scroll_up)
        mp.remove_key_binding("__forced_"..o.key_scroll_down)
        scroll_bound = false
    end
end

local add_page_bindings
local remove_page_bindings

local function filter_bindings()
    statistics_search_active = true
    input.get({
        prompt = tr("Filter gestures / bindings:"),
        opened = function ()
            -- This is necessary to close the console if the oneshot
            -- display_timer expires without typing anything.
            searched_text = ""

            -- Must be re-bound to override the console.lua bindings.
            remove_page_bindings()
            bind_scroll()
        end,
        edited = function (text)
            reset_scroll_offsets()
            searched_text = search_lower(text)
            print_page(curr_page)
            if display_timer.oneshot then
                display_timer:kill()
                display_timer:resume()
            end
        end,
        closed = function ()
            statistics_search_active = false
            searched_text = nil
            if display_timer:is_enabled() then
                add_page_bindings()
                print_page(curr_page)
                if display_timer.oneshot then
                    display_timer:kill()
                    display_timer:resume()
                end
            end
        end,
    })
end

local function bind_search()
    mp.add_forced_key_binding(o.key_search, "__forced_"..o.key_search, filter_bindings)
end

local function unbind_search()
    mp.remove_key_binding("__forced_"..o.key_search)
end

local function bind_exit()
    -- Don't bind in oneshot mode because if ESC is pressed right when the stats
    -- stop being displayed, it would unintentionally trigger any user-defined
    -- ESC binding.
    if not display_timer.oneshot then
        mp.add_forced_key_binding(o.key_exit, "__forced_" .. o.key_exit, function ()
            process_key_binding(false)
        end)
    end
end

local function unbind_exit()
    mp.remove_key_binding("__forced_" .. o.key_exit)
end

local function update_scroll_bindings(k)
    if pages[k].scroll then
        bind_scroll()
    else
        unbind_scroll()
    end

    if k == o.key_page_4 then
        bind_search()
    else
        unbind_search()
    end
end

-- Add keybindings for every page
add_page_bindings = function()
    local function a(k)
        return function()
            reset_scroll_offsets()
            update_scroll_bindings(k)
            curr_page = k
            print_page(k)
            if display_timer.oneshot then display_timer:kill() ; display_timer:resume() end
        end
    end
    for k, _ in pairs(pages) do
        mp.add_forced_key_binding(k, "__forced_"..k, a(k), {repeatable=true})
    end
    update_scroll_bindings(curr_page)
    bind_exit()
end


-- Remove keybindings for every page
remove_page_bindings = function()
    for k, _ in pairs(pages) do
        mp.remove_key_binding("__forced_"..k)
    end
    unbind_scroll()
    unbind_search()
    unbind_exit()
end


local function hide_stats()
    display_timer:kill()
    cache_recorder_timer:stop()
    mp.unobserve_property(record_sync)
    mp.unobserve_property(redraw_sync)
    init_sync()
    if tm_viz_prev ~= nil then
        mp.set_property_native("tone-mapping-visualize", tm_viz_prev)
        tm_viz_prev = nil
    end
    if stats_visible then clear_screen() end
    remove_page_bindings()
end

process_key_binding = function(oneshot)
    reset_scroll_offsets()
    -- Stats are already being displayed
    if display_timer:is_enabled() then
        -- Previous and current keys were oneshot -> restart timer
        if display_timer.oneshot and oneshot then
            display_timer:kill()
            print_page(curr_page)
            display_timer:resume()
        -- Previous and current keys were toggling -> end toggling
        elseif not display_timer.oneshot and not oneshot then
            hide_stats()
        end
    -- No stats are being displayed yet
    else
        if not oneshot and o.plot_tonemapping_lut then
            tm_viz_prev = mp.get_property_native("tone-mapping-visualize")
            mp.set_property_native("tone-mapping-visualize", true)
        end
        if not oneshot then
            cache_ahead_buf = {0, pos = 1, len = 50, max = 0}
            cache_speed_buf = {0, pos = 1, len = 50, max = 0}
            cache_recorder_timer:resume()
            for _, prop in ipairs(sync_props) do
                mp.observe_property(prop, "number", record_sync)
            end
            if o.plot_sync_every_frame then
                -- time-pos changes with every frame. Observed after the sync
                -- properties, it comes when their values are recorded.
                mp.observe_property("time-pos", "number", redraw_sync)
            end
        end
        display_timer:kill()
        display_timer.oneshot = oneshot
        display_timer.timeout = oneshot and o.duration or o.redraw_delay
        add_page_bindings()
        print_page(curr_page)
        display_timer:resume()
    end
end


-- Create the timer used for redrawing (toggling) or clearing the screen (oneshot)
-- The duration here is not important and always set in process_key_binding()
display_timer = mp.add_periodic_timer(o.duration,
    function()
        if display_timer.oneshot then
            display_timer:kill() ; clear_screen() ; remove_page_bindings()
            -- Close the console only if it was opened for searching bindings.
            if statistics_search_active then
                input.terminate()
            end
        else
            print_page(curr_page)
        end
    end)
display_timer:kill()

-- Single invocation key binding
mp.add_key_binding(nil, "display-stats", function() process_key_binding(true) end,
    {repeatable=true})

-- Toggling key binding
mp.add_key_binding(nil, "display-stats-toggle", function() process_key_binding(false) end,
    {repeatable=false})

for k, page in pairs(pages) do
    -- Single invocation key bindings for specific pages, e.g.:
    -- "e script-binding stats/display-page-2"
    mp.add_key_binding(nil, "display-page-" .. page.idx, function()
        curr_page = k
        process_key_binding(true)
    end, {repeatable=true})

    -- Key bindings to toggle a specific page, e.g.:
    -- "h script-binding stats/display-page-4-toggle".
    mp.add_key_binding(nil, "display-page-" .. page.idx .. "-toggle", function()
        curr_page = k
        process_key_binding(false)
    end, {repeatable=false})
end

-- One request property survives script startup; replies carry its revision so the app
-- can discard notifications from a superseded tap.
local request_property = "user-data/mpvrx/statistics-request"
local state_property = "user-data/mpvrx/statistics-state"
local request_revision
local requested_page = 0
local console_pending
local reconciling = false

local function console_open()
    return mp.get_property_bool("user-data/mpv/console/open", false)
end

local function publish_page(page)
    if request_revision then
        mp.set_property(state_property, request_revision .. ":" .. page)
    end
end

local function set_console(active)
    console_pending = active
    if active then
        mp.commandv("script-binding", "console/enable")
    else
        -- console.lua's first disable only leaves history-search mode, if active.
        mp.commandv("script-message-to", "console", "disable")
        mp.commandv("script-message-to", "console", "disable")
    end
end

local function show_page(index)
    for key, page in pairs(pages) do
        if page.idx == index then
            if display_timer:is_enabled() and not display_timer.oneshot then
                reset_scroll_offsets()
                curr_page = key
                update_scroll_bindings(key)
                print_page(key)
            else
                -- Unlike the stock toggle, explicit selection also replaces a one-shot.
                hide_stats()
                curr_page = key
                process_key_binding(false)
            end
            return
        end
    end
    mp.msg.error("Unknown statistics page: " .. tostring(index))
end

local function reconcile()
    if not request_revision then return end
    reconciling = true
    local native_page = requested_page >= 1 and requested_page <= 7 or requested_page == 9
    if not native_page or console_pending ~= nil or console_open() then
        if statistics_search_active then
            statistics_search_active = false
            console_pending = false
            input.terminate()
        end
        hide_stats()
    end

    -- Finish the outstanding console operation before issuing its opposite. Otherwise
    -- a late "open" can resurrect Console after a newer Off or Page 6 request.
    if console_pending ~= nil then
        reconciling = false
        return
    end
    local wants_console = requested_page == 8
    if wants_console ~= console_open() then
        set_console(wants_console)
        reconciling = false
        return
    end
    if native_page then
        -- mpv's internal performance page is key 0, distinct from the app's Off.
        show_page(requested_page == 9 and 0 or requested_page)
    end
    publish_page(requested_page)
    reconciling = false
end

before_page_render = function(index)
    if reconciling then return true end
    requested_page = index == 0 and 9 or index
    if statistics_search_active and index == 4 then
        publish_page(requested_page)
        return true
    end
    if console_pending ~= nil or console_open() then
        if console_pending == nil then set_console(false) end
        return false
    end
    publish_page(requested_page)
    return true
end

statistics_hidden = function()
    if not reconciling then
        requested_page = 0
        publish_page(0)
    end
end

-- String-format reads of user-data JSON-quote strings; native reads preserve the payload.
mp.observe_property(request_property, "native", function(_, value)
    if value == nil then return end
    if type(value) ~= "string" then
        mp.msg.error("Invalid statistics request type: " .. type(value))
        return
    end
    local revision, page = value:match("^(%d+):(%d+)$")
    page = tonumber(page)
    if not revision or not page or page > 9 then
        mp.msg.error("Invalid statistics request: " .. tostring(value))
        return
    end
    request_revision = revision
    requested_page = page
    reconcile()
end)

mp.observe_property("user-data/mpv/console/open", "bool", function(_, value)
    if not request_revision then return end
    if statistics_search_active then return end
    if console_pending ~= nil then
        if (value == true) ~= console_pending then return end
        console_pending = nil
    elseif console_open() then
        requested_page = 8
    elseif requested_page == 8 then
        requested_page = 0
    end
    reconcile()
end)

mp.observe_property("user-data/mpvrx/statistics-language", "native", function(_, value)
    if value == nil then
        labels, case_fold = {}, {}
        return
    end
    local data, err
    if type(value) == "string" then data, err = utils.parse_json(value) end
    if type(data) ~= "table" or type(data.labels) ~= "table" or type(data.case_fold) ~= "table" then
        mp.msg.error("Invalid statistics translations: " .. tostring(err or type(value)))
        return
    end
    labels, case_fold = data.labels, data.case_fold
end)

mp.observe_property("user-data/mpvrx/statistics-android", "native", function(_, value)
    if not value then
        android_stats = {}
        return
    end
    if type(value) ~= "string" then
        mp.msg.error("Invalid Android statistics type: " .. type(value))
        return
    end
    local data, err = utils.parse_json(value)
    if type(data) ~= "table" then
        mp.msg.error("Invalid Android statistics: " .. tostring(err))
        return
    end
    android_stats = data
end)

mp.register_script_message("mpvrx-stats-scroll", function(delta)
    delta = tonumber(delta)
    if not delta or delta == 0 or delta ~= math.floor(delta) then
        mp.msg.error("Invalid statistics scroll delta")
        return
    end
    if requested_page == 8 and console_open() then
        -- Wheel/Up/Down edit command history. Resolve Console's real log bindings
        -- instead of relying on its version-dependent "_console_N" numbering.
        local key = delta > 0 and "shift+down" or "shift+up"
        for _, binding in ipairs(mp.get_property_native("input-bindings", {})) do
            local target = (binding.cmd or ""):match("script%-binding%s+(console/[%w_]+)%s*$")
            if target and (binding.key or ""):lower() == key then
                for _ = 1, math.min(100, math.abs(delta)) do
                    mp.commandv("script-binding", target)
                end
                return
            end
        end
        mp.msg.error("Console log scroll binding is unavailable")
        return
    end
    if display_timer:is_enabled() and pages[curr_page].scroll and
       (not console_open() or statistics_search_active) then
        scroll_delta(max(-100, min(100, delta)))
    end
end)

-- Reprint stats immediately when VO was reconfigured, only when toggled
mp.register_event("video-reconfig",
    function()
        if display_timer:is_enabled() and not display_timer.oneshot then
            print_page(curr_page)
        end
    end)

if o.bindlist ~= "no" then
    -- This is a special mode to print key bindings to the terminal,
    -- Adjust the print format and level to make it print only the key bindings.
    mp.set_property("msg-level", "all=no,statusline=status")
    mp.set_property("term-osd", "force")
    mp.set_property_bool("msg-module", false)
    mp.set_property_bool("msg-time", false)
    -- wait for all other scripts to finish init
    mp.add_timeout(0, function()
        if o.bindlist:sub(1, 1) == "-" then
            o.no_ass_b0 = ""
            o.no_ass_b1 = ""
        end
        o.ass_formatting = false
        o.no_ass_indent = " "
        eval_ass_formatting()
        mp.osd_message(keybinding_info(false, true))
        -- wait for next tick to print status line and flush it without clearing
        mp.add_timeout(0, function()
            mp.command("flush-status-line no")
            mp.command("quit")
        end)
    end)
end

mp.observe_property("osd-width", "native", update_scale)
mp.observe_property("osd-height", "native", update_scale)
mp.observe_property("osd-scale-by-window", "native", update_scale)
mp.observe_property("options/script-opts", "native", update_console_scale)

local function update_property_cache(name, value)
    property_cache[name] = value
end

mp.observe_property('current-window-scale', 'native', update_property_cache)
mp.observe_property('display-names', 'string', update_property_cache)
mp.observe_property('hwdec-current', 'string', update_property_cache)
