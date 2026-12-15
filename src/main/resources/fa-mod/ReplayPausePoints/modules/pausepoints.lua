-- Replay Pause Points: pauses a replay when it reaches chosen game times.
--
-- Pause points come from the panel (click it to enter a time), from the event list (click an
-- upcoming event to pause shortly before it) or from an optional cue file written by an external
-- tool before the replay starts:
--
--   /preferences/replay_pause_points.lua  (the folder that holds Game.prefs)
--
--   ReplayPausePoints = {
--       replayId = "28248297",
--       focusPlayer = "Name",   -- watch from this player's army (the name they had in that game)
--       reporter = "Name",      -- shown in the panel (names as in that game)
--       offender = "Name",
--       fastForward = true,    -- run at max speed until shortly before a pause point
--       eventLeadIn = 5,        -- seconds to pause before a clicked event
--       points = { { at = 1080, label = "18:00" } },
--       events = { { at = 1075, source = "Player", text = "what happened", color = "ffff6b6b" } },
--   }
--
-- The cue only applies to the replay whose id matches, so a stale file never affects another replay.
--
-- Panel: click = set a time, drag = move (position is remembered), right-click = default position.
-- Event list: click an upcoming event = pause before it, wheel = scroll, right-click the header =
-- follow the replay again, left-click the header = collapse.

local UIUtil = import('/lua/ui/uiutil.lua')
local LayoutHelpers = import('/lua/maui/layouthelpers.lua')
local Bitmap = import('/lua/maui/bitmap.lua').Bitmap
local GameMain = import('/lua/ui/game/gamemain.lua')
local Prefs = import('/lua/user/prefs.lua')
local Dragger = import('/lua/maui/dragger.lua').Dragger

local CUE_FILE = '/preferences/replay_pause_points.lua'
local BEAT_KEY = 'ReplayPausePoints'
local MAX_LABEL_LENGTH = 40
local POSITION_PREF = 'ReplayPausePointsPosition'
-- a press that moves less than this is a click (opens the time dialog), not a drag
local DRAG_THRESHOLD = 4

-- Fast-forward ramps the requested speed up and measures game seconds per real second at each step.
-- It keeps the fastest step that was measurably faster: asking for more than the machine can run
-- does not go faster, it only starves the UI of frames.
local SPEED_START = 5
local SPEED_STEP = 5
local SPEED_CAP = 50
local MEASURE_SECONDS = 2       -- real seconds measured per step
local MIN_GAIN = 1.10           -- a step must be 10 % faster than the best so far to count
-- game seconds before a pause point at which fast-forward drops back to normal speed,
-- so the pause is not overshot and the lead-up plays at normal speed
local SLOWDOWN_WINDOW = 15
local DEFAULT_EVENT_LEAD_IN = 5
-- the event list refreshes at most this often in real time, however fast the replay runs
local LIST_REFRESH_SECONDS = 0.25

local PANEL_WIDTH = 170
local PANEL_HEIGHT = 40
local PARTY_LINE_HEIGHT = 13
local MAX_PARTY_NAME_CHARS = 20
local COLOR_REPORTER = 'ff6bb8ff'
local COLOR_OFFENDER = 'ffff6b6b'
local LIST_WIDTH = 470
local LIST_ROWS = 12
local ROW_HEIGHT = 15
local HEADER_HEIGHT = 18
local MAX_ROW_CHARS = 78

local COLOR_PAST = 'ff6e6e6e'
local COLOR_TARGET = 'ffffd24d'
local COLOR_DEFAULT = 'ffffffff'
local BG = 'C0000000'
local BG_HOVER = 'E0202020'
local ROW_HOVER = '40ffffff'
local ROW_TARGET = '30ffd24d'
local ROW_NONE = '00000000'

local FILTER_HEIGHT = 16
local KINDS_PREF = 'ReplayPausePointsKinds'
-- filter toggles in display order; 'key' is the event kind from the cue
local KINDS = {
    { key = 'chat', label = 'Chat' },
    { key = 'ping', label = 'Pings' },
    { key = 'marker', label = 'Markers' },
    { key = 'selfdestruct', label = 'Self-D' },
    { key = 'focus', label = 'View' },
    { key = 'system', label = 'System' },
    { key = 'other', label = 'Other' },
}
local KIND_SHORT = {
    chat = 'chat', ping = 'ping', marker = 'mark', selfdestruct = 'sd',
    focus = 'view', system = 'sys', other = '',
}
local COLOR_FILTER_ON = 'ffffffff'
local COLOR_FILTER_OFF = 'ff5a5a5a'

local points = {}
local events = {}
local visible = {}           -- indices into events that pass the player and kind filters
local players = {}           -- { name, role, count } of everyone with events
local playerIndex = 0        -- 0: all players, else the index into players
local kindEnabled = {}       -- kind key -> false when hidden; missing means shown
local kindCounts = {}        -- kind key -> number of events of that kind
local settings = { fastForward = false, eventLeadIn = DEFAULT_EVENT_LEAD_IN }
local controls = { filters = {} }
local dialog = nil
local watching = false
local pendingFastForward = false
local pendingFocus = nil     -- player name to watch from, applied on the first beat
local parties = {}           -- { reporter = name, offender = name } from the cue
local ff = nil              -- fast-forward state while running, see StartFastForward
local listTop = nil          -- nil: follow the replay, else the first event index shown
local listCollapsed = false
local targetEvent = nil      -- index of the event the current pause point was set from
local lastListRefresh = 0

local function FormatTime(seconds)
    local total = math.floor(seconds)
    local hours = math.floor(total / 3600)
    local minutes = math.floor(math.mod(total, 3600) / 60)
    local secs = math.mod(total, 60)
    return string.format('%02d:%02d:%02d', hours, minutes, secs)
end

local function Truncate(text, length)
    if type(text) ~= 'string' then
        return ''
    end
    if string.len(text) > length then
        return string.sub(text, 1, length - 3) .. '...'
    end
    return text
end

local function SetSpeed(speed)
    ConExecute('WLD_GameSpeed ' .. speed)
end

local function UpdatePanel()
    if not controls.time then
        return
    end
    local upcoming = points[1]
    if not upcoming then
        controls.time:SetText('No pause set')
        controls.label:SetText('')
        return
    end
    controls.time:SetText('Pause at ' .. FormatTime(upcoming.at))
    local extra = table.getn(points) - 1
    local label = upcoming.label or ''
    if extra > 0 then
        label = label .. ' (+' .. extra .. ')'
    end
    if ff then
        label = string.format('>> +%d  %s', ff.speed, label)
    end
    controls.label:SetText(label)
end

--#region event list

local function EventCount()
    return table.getn(events)
end

local function VisibleCount()
    return table.getn(visible)
end

-- Rebuilds the filtered view: the selected player (or everyone) and the enabled event kinds.
local function RebuildVisible()
    visible = {}
    local player = players[playerIndex]
    for index, event in events do
        if kindEnabled[event.kind] ~= false and (not player or event.source == player.name) then
            table.insert(visible, index)
        end
    end
    listTop = nil
    -- every row shows a different event now
    if controls.rows then
        for _, row in controls.rows do
            row.lineIndex = nil
        end
    end
end

-- Players in the event list: the reported player first, then the reporter, then by number of events.
-- Also counts the events of each kind, for the filter toggles.
local function BuildPlayers()
    local byName = {}
    players = {}
    kindCounts = {}
    for _, event in events do
        kindCounts[event.kind] = (kindCounts[event.kind] or 0) + 1
        if event.role ~= 'system' and event.source ~= '' then
            local player = byName[event.source]
            if not player then
                player = { name = event.source, role = event.role, color = event.color, count = 0 }
                byName[event.source] = player
                table.insert(players, player)
            end
            player.count = player.count + 1
        end
    end
    local rank = { offender = 1, reporter = 2 }
    table.sort(players, function(a, b)
        local ra, rb = rank[a.role] or 3, rank[b.role] or 3
        if ra ~= rb then
            return ra < rb
        end
        if a.count ~= b.count then
            return a.count > b.count
        end
        return a.name < b.name
    end)
end

local function MaxListTop()
    return math.max(1, VisibleCount() - LIST_ROWS + 1)
end

-- one past event stays visible above the upcoming ones for context
local function FollowTop()
    local now = GetGameTimeSeconds()
    local position = VisibleCount() + 1
    for i, index in visible do
        if events[index].at >= now then
            position = i
            break
        end
    end
    return math.max(1, math.min(position - 1, MaxListTop()))
end

-- only touches a control when its value changed, so a refresh where nothing moved costs nothing
local function SetRowText(row, text)
    if row.shownText ~= text then
        row.shownText = text
        row.text:SetText(text)
    end
end

local function SetRowColor(row, color)
    if row.shownColor ~= color then
        row.shownColor = color
        row.text:SetColor(color)
    end
end

local function SetRowBackground(row, color)
    if row.shownBackground ~= color then
        row.shownBackground = color
        row:SetSolidColor(color)
    end
end

local function SetRowVisible(row, visible)
    if row.shownVisible ~= visible then
        row.shownVisible = visible
        if visible then
            row:Show()
        else
            row:Hide()
        end
    end
end

local function RefreshList()
    if not controls.list then
        return
    end
    lastListRefresh = GetSystemTimeSeconds()
    local mode = listTop and 'wheel: scroll, right-click here: follow' or 'following replay, wheel: scroll'
    mode = mode .. ', right-click event: its player'
    local header = string.format('Events %d/%d  %s  %s', VisibleCount(), EventCount(),
        listCollapsed and '[+]' or '[-]', listCollapsed and '' or mode)
    if controls.shownHeader ~= header then
        controls.shownHeader = header
        controls.header:SetText(header)
    end
    for _, filter in controls.filters do
        SetRowVisible(filter, not listCollapsed)
    end
    if listCollapsed then
        for _, row in controls.rows do
            SetRowVisible(row, false)
        end
        return
    end
    local now = GetGameTimeSeconds()
    local top = listTop or FollowTop()
    for i, row in controls.rows do
        local index = visible[top + i - 1]
        local event = index and events[index]
        row.eventIndex = index
        if event then
            SetRowVisible(row, true)
            if row.lineIndex ~= index then
                row.lineIndex = index
                local kind = KIND_SHORT[event.kind] or ''
                SetRowText(row, Truncate(string.format('%s %-4s %s: %s', FormatTime(event.at), kind, event.source,
                    event.text), MAX_ROW_CHARS))
            end
            row.past = event.at < now
            if index == targetEvent and not row.past then
                SetRowColor(row, COLOR_TARGET)
                row.baseColor = ROW_TARGET
            else
                SetRowColor(row, row.past and COLOR_PAST or event.color)
                row.baseColor = ROW_NONE
            end
            if not row.hovered then
                SetRowBackground(row, row.baseColor)
            end
        else
            SetRowVisible(row, false)
        end
    end
end

local function Scroll(delta)
    listTop = math.max(1, math.min((listTop or FollowTop()) + delta, MaxListTop()))
    RefreshList()
end

local function HandleWheel(event)
    Scroll(event.WheelRotation > 0 and -3 or 3)
end

--#endregion

--#region pause points and fast-forward

local function AddPoint(seconds, label)
    if type(seconds) ~= 'number' or seconds < 0 then
        return false
    end
    table.insert(points, { at = seconds, label = Truncate(label, MAX_LABEL_LENGTH) })
    return true
end

local function SortPoints()
    table.sort(points, function(a, b) return a.at < b.at end)
end

-- fast-forward starts on the next beat, once the sim is running
local function ArmFastForward()
    if settings.fastForward then
        pendingFastForward = true
    end
end

local function StartFastForward(now)
    ff = {
        speed = SPEED_START,
        bestSpeed = SPEED_START,
        bestRate = 0,
        holding = false,
        wall = GetSystemTimeSeconds(),
        game = now,
    }
    SetSpeed(ff.speed)
    LOG(string.format('Replay Pause Points: fast-forward from %s towards the pause at %s', FormatTime(now),
        FormatTime(points[1].at)))
    UpdatePanel()
end

local function StopFastForward()
    if ff then
        ff = nil
        SetSpeed(0)
        UpdatePanel()
    end
end

-- Measures the step just run; climbs while each step is clearly faster, else returns to the best step.
local function TuneFastForward(now)
    if not ff or ff.holding then
        return
    end
    local wall = GetSystemTimeSeconds()
    if now <= ff.game then
        -- paused or not started yet: nothing to measure, restart the window
        ff.wall = wall
        return
    end
    local elapsed = wall - ff.wall
    if elapsed < MEASURE_SECONDS then
        return
    end
    local rate = (now - ff.game) / elapsed
    ff.wall = wall
    ff.game = now
    local faster = rate > ff.bestRate * MIN_GAIN
    if faster then
        ff.bestRate = rate
        ff.bestSpeed = ff.speed
    end
    if faster and ff.speed < SPEED_CAP then
        ff.speed = math.min(ff.speed + SPEED_STEP, SPEED_CAP)
        SetSpeed(ff.speed)
    else
        ff.holding = true
        if ff.speed ~= ff.bestSpeed then
            ff.speed = ff.bestSpeed
            SetSpeed(ff.speed)
        end
        LOG(string.format('Replay Pause Points: fast-forward holds at +%d (%.1f game seconds per second)',
            ff.bestSpeed, ff.bestRate))
    end
    UpdatePanel()
end

local function SetSinglePause(seconds, label, eventIndex)
    points = {}
    targetEvent = eventIndex
    if seconds then
        AddPoint(seconds, label)
        ArmFastForward()
    else
        StopFastForward()
    end
    UpdatePanel()
    RefreshList()
end

-- Watches the replay from the named player's army; the name is the one they had in this game.
local function FocusPlayer(name)
    for index, army in GetArmiesTable().armiesTable do
        if army.nickname == name then
            SetFocusArmy(index)
            return
        end
    end
    WARN('Replay Pause Points: the cue player is not one of the armies, focus unchanged')
end

local function OnBeat()
    local now = GetGameTimeSeconds()
    local upcoming = points[1]

    if pendingFocus then
        local name = pendingFocus
        pendingFocus = nil
        FocusPlayer(name)
    end

    if pendingFastForward then
        pendingFastForward = false
        if upcoming and upcoming.at - now > SLOWDOWN_WINDOW then
            StartFastForward(now)
        end
    end
    if ff then
        if not upcoming or upcoming.at - now <= SLOWDOWN_WINDOW then
            StopFastForward()
        else
            TuneFastForward(now)
        end
    end

    if upcoming and now >= upcoming.at then
        -- drop every point already passed, so a fast-forwarded replay pauses once, not once per point
        while points[1] and points[1].at <= now do
            table.remove(points, 1)
        end
        SessionRequestPause()
        LOG(string.format('Replay Pause Points: paused at %s', FormatTime(now)))
        UpdatePanel()
    end

    if GetSystemTimeSeconds() - lastListRefresh >= LIST_REFRESH_SECONDS then
        RefreshList()
    end
end

local function EnsureWatching()
    if watching then
        return
    end
    watching = true
    -- not throttled: at high replay speed a throttled check would overshoot by several seconds
    GameMain.AddBeatFunction(OnBeat, false, BEAT_KEY)
end

--#endregion

local ShowParties -- defined with the panel below

local function LoadCue()
    if not DiskGetFileInfo(CUE_FILE) then
        return
    end
    local env = {}
    local ok, err = pcall(doscript, CUE_FILE, env)
    if not ok then
        WARN('Replay Pause Points: cue file could not be read: ' .. tostring(err))
        return
    end
    local cue = env.ReplayPausePoints
    if type(cue) ~= 'table' then
        return
    end
    local replayId = UIUtil.GetReplayId()
    if not replayId or tostring(cue.replayId) ~= tostring(replayId) then
        return
    end
    settings.fastForward = cue.fastForward == true
    if type(cue.focusPlayer) == 'string' and cue.focusPlayer ~= '' then
        pendingFocus = cue.focusPlayer
    end
    if type(cue.reporter) == 'string' and cue.reporter ~= '' then
        parties.reporter = cue.reporter
    end
    if type(cue.offender) == 'string' and cue.offender ~= '' then
        parties.offender = cue.offender
    end
    ShowParties()
    if type(cue.eventLeadIn) == 'number' and cue.eventLeadIn >= 0 then
        settings.eventLeadIn = cue.eventLeadIn
    end

    local added = 0
    if type(cue.points) == 'table' then
        for _, point in cue.points do
            if type(point) == 'table' and AddPoint(tonumber(point.at), point.label) then
                added = added + 1
            end
        end
    end
    if added > 0 then
        SortPoints()
        ArmFastForward()
    end

    if type(cue.events) == 'table' then
        for _, event in cue.events do
            local at = type(event) == 'table' and tonumber(event.at)
            if at and at >= 0 then
                table.insert(events, {
                    at = at,
                    source = type(event.source) == 'string' and event.source or '',
                    text = type(event.text) == 'string' and event.text or '',
                    color = type(event.color) == 'string' and event.color or COLOR_DEFAULT,
                    role = type(event.role) == 'string' and event.role or 'other',
                    kind = KIND_SHORT[event.kind] and event.kind or 'other',
                })
            end
        end
        table.sort(events, function(a, b) return a.at < b.at end)
        BuildPlayers()
        RebuildVisible()
    end
    LOG('Replay Pause Points: ' .. added .. ' pause point(s) and ' .. EventCount() .. ' event(s) from cue file')
end

-- Accepts HH:MM:SS, MM:SS or plain minutes.
local function ParseTime(text)
    if type(text) ~= 'string' then
        return nil
    end
    local _, _, h, m, s = string.find(text, '^%s*(%d+):(%d+):(%d+)%s*$')
    if h then
        return tonumber(h) * 3600 + tonumber(m) * 60 + tonumber(s)
    end
    _, _, m, s = string.find(text, '^%s*(%d+):(%d+)%s*$')
    if m then
        return tonumber(m) * 60 + tonumber(s)
    end
    _, _, m = string.find(text, '^%s*(%d+)%s*$')
    if m then
        return tonumber(m) * 60
    end
    return nil
end

local function ShowTimeDialog()
    if dialog then
        return
    end
    dialog = UIUtil.CreateInputDialog(GetFrame(0), LOC('Pause at (HH:MM:SS, MM:SS or minutes, empty clears)'),
        function(self, text)
            SetSinglePause(ParseTime(text), '', nil)
        end
    )
    local upcoming = points[1]
    dialog.inputBox:SetText(upcoming and FormatTime(upcoming.at) or '')
    dialog.OnClosed = function()
        dialog = nil
    end
end

--#region panel position

local function Clamp(value, low, high)
    if high < low then
        return low
    end
    if value < low then
        return low
    elseif value > high then
        return high
    end
    return value
end

-- keeps the panel on screen, also when a saved position came from a larger resolution
local function PlaceAt(left, top)
    local frame = GetFrame(0)
    local bg = controls.bg
    bg.Left:Set(Clamp(left, frame.Left(), frame.Right() - bg.Width()))
    bg.Top:Set(Clamp(top, frame.Top(), frame.Bottom() - bg.Height()))
end

local function PlaceAtDefault()
    local frame = GetFrame(0)
    -- left of top-center: the right side is where 'Pause replays at time' and score panels sit
    LayoutHelpers.AtTopIn(controls.bg, frame, 0)
    LayoutHelpers.AtHorizontalCenterIn(controls.bg, frame, -260)
end

local function RestorePosition()
    local saved = Prefs.GetFromCurrentProfile(POSITION_PREF)
    if type(saved) == 'table' and type(saved.left) == 'number' and type(saved.top) == 'number' then
        PlaceAt(saved.left, saved.top)
    else
        PlaceAtDefault()
    end
end

local function StartDrag(event)
    local bg = controls.bg
    local startX, startY = event.MouseX, event.MouseY
    local offsetX, offsetY = startX - bg.Left(), startY - bg.Top()
    local moved = false
    local drag = Dragger()
    drag.OnMove = function(self, x, y)
        if not moved and math.abs(x - startX) < DRAG_THRESHOLD and math.abs(y - startY) < DRAG_THRESHOLD then
            return
        end
        moved = true
        PlaceAt(x - offsetX, y - offsetY)
    end
    drag.OnRelease = function(self, x, y)
        if moved then
            -- written to Game.prefs by the game when it closes
            Prefs.SetToCurrentProfile(POSITION_PREF, { left = bg.Left(), top = bg.Top() })
        else
            ShowTimeDialog()
        end
        self:Destroy()
    end
    drag.OnCancel = function(self)
        self:Destroy()
    end
    PostDragger(bg:GetRootFrame(), event.KeyCode, drag)
end

--#endregion

-- Reporter and reported player under the pause time; the panel grows by one line per known name.
function ShowParties()
    if not controls.bg then
        return
    end
    local lines = 0
    local function Line(control, prefix, name)
        if name then
            control:SetText(prefix .. Truncate(name, MAX_PARTY_NAME_CHARS))
            control:Show()
            lines = lines + 1
        else
            control:SetText('')
            control:Hide()
        end
    end
    Line(controls.offender, 'Offender: ', parties.offender)
    Line(controls.reporter, 'Reporter: ', parties.reporter)
    LayoutHelpers.SetHeight(controls.bg, PANEL_HEIGHT + lines * PARTY_LINE_HEIGHT)
end

local function CreatePanel()
    local frame = GetFrame(0)

    controls.bg = Bitmap(frame)
    controls.bg:SetSolidColor(BG)
    LayoutHelpers.SetDimensions(controls.bg, PANEL_WIDTH, PANEL_HEIGHT)
    controls.bg.Depth:Set(function() return frame.Depth() + 100 end)
    RestorePosition()

    controls.time = UIUtil.CreateText(controls.bg, '', 14, UIUtil.bodyFont, true)
    controls.time:DisableHitTest()
    LayoutHelpers.AtHorizontalCenterIn(controls.time, controls.bg)
    LayoutHelpers.AtTopIn(controls.time, controls.bg, 4)

    controls.label = UIUtil.CreateText(controls.bg, '', 11, UIUtil.bodyFont, true)
    controls.label:DisableHitTest()
    LayoutHelpers.AtHorizontalCenterIn(controls.label, controls.bg)
    LayoutHelpers.Below(controls.label, controls.time, 1)

    controls.offender = UIUtil.CreateText(controls.bg, '', 11, UIUtil.bodyFont, true)
    controls.offender:DisableHitTest()
    controls.offender:SetColor(COLOR_OFFENDER)
    LayoutHelpers.AtHorizontalCenterIn(controls.offender, controls.bg)
    controls.offender.Top:Set(function() return controls.label.Bottom() + 1 end)

    controls.reporter = UIUtil.CreateText(controls.bg, '', 11, UIUtil.bodyFont, true)
    controls.reporter:DisableHitTest()
    controls.reporter:SetColor(COLOR_REPORTER)
    LayoutHelpers.AtHorizontalCenterIn(controls.reporter, controls.bg)
    -- directly under the offender line, or in its place when there is no offender name
    controls.reporter.Top:Set(function()
        return (parties.offender and controls.offender or controls.label).Bottom() + 1
    end)
    ShowParties()

    controls.bg.HandleEvent = function(self, event)
        if event.Type == 'MouseEnter' then
            self:SetSolidColor(BG_HOVER)
        elseif event.Type == 'MouseExit' then
            self:SetSolidColor(BG)
        elseif event.Type == 'ButtonPress' then
            if event.Modifiers.Right then
                -- right-click puts the panel back in its default spot
                Prefs.SetToCurrentProfile(POSITION_PREF, nil)
                PlaceAtDefault()
            else
                StartDrag(event)
            end
            return true
        end
        return false
    end
end

--#region filters

local function ListHeight()
    if listCollapsed then
        return HEADER_HEIGHT
    end
    return HEADER_HEIGHT + 2 * FILTER_HEIGHT + LIST_ROWS * ROW_HEIGHT + 4
end

local function RefreshFilters()
    local selector = controls.playerSelector
    if not selector then
        return
    end
    local player = players[playerIndex]
    if player then
        selector.text:SetText(string.format('Player %d/%d: %s (%s, %d events)   click: next, right-click: back',
            playerIndex, table.getn(players), player.name, player.role, player.count))
        selector.text:SetColor(player.color)
    else
        selector.text:SetText(string.format('Player: all (%d with events)   click: next, right-click: back',
            table.getn(players)))
        selector.text:SetColor(COLOR_DEFAULT)
    end
    for _, toggle in controls.kindToggles do
        toggle.text:SetText(toggle.label .. ' ' .. (kindCounts[toggle.key] or 0))
        toggle.text:SetColor(kindEnabled[toggle.key] == false and COLOR_FILTER_OFF or COLOR_FILTER_ON)
    end
end

local function ApplyFilters()
    RebuildVisible()
    RefreshFilters()
    RefreshList()
end

-- 0 is "all players"; wraps around in both directions
local function SelectPlayer(index)
    local count = table.getn(players)
    if index < 0 then
        index = count
    elseif index > count then
        index = 0
    end
    playerIndex = index
    ApplyFilters()
end

-- right-clicking an event shows only that player's events, or everyone again when already filtered to them
local function TogglePlayerOf(event)
    local current = players[playerIndex]
    if current and current.name == event.source then
        SelectPlayer(0)
        return
    end
    for index, player in players do
        if player.name == event.source then
            SelectPlayer(index)
            return
        end
    end
end

local function SaveKinds()
    local hidden = {}
    for key, enabled in kindEnabled do
        if enabled == false then
            hidden[key] = true
        end
    end
    Prefs.SetToCurrentProfile(KINDS_PREF, hidden)
end

local function LoadKinds()
    local hidden = Prefs.GetFromCurrentProfile(KINDS_PREF)
    if type(hidden) == 'table' then
        for key, value in hidden do
            if value == true then
                kindEnabled[key] = false
            end
        end
    end
end

local function CreateFilterButton(parent, onClick)
    local button = Bitmap(parent)
    button:SetSolidColor(ROW_NONE)
    button.text = UIUtil.CreateText(button, '', 11, UIUtil.bodyFont, true)
    button.text:DisableHitTest()
    LayoutHelpers.AtLeftIn(button.text, button, 3)
    LayoutHelpers.AtVerticalCenterIn(button.text, button)
    button.HandleEvent = function(self, event)
        if event.Type == 'MouseEnter' then
            self:SetSolidColor(ROW_HOVER)
        elseif event.Type == 'MouseExit' then
            self:SetSolidColor(ROW_NONE)
        elseif event.Type == 'ButtonPress' then
            onClick(event.Modifiers.Right)
            return true
        elseif event.Type == 'WheelRotation' then
            HandleWheel(event)
            return true
        end
        return false
    end
    table.insert(controls.filters, button)
    return button
end

local function CreateFilters(list)
    local selector = CreateFilterButton(list, function(back)
        SelectPlayer(playerIndex + (back and -1 or 1))
    end)
    LayoutHelpers.SetDimensions(selector, LIST_WIDTH - 8, FILTER_HEIGHT)
    LayoutHelpers.AtLeftTopIn(selector, list, 4, HEADER_HEIGHT)
    controls.playerSelector = selector

    -- only kinds this replay has; a toggle for an empty kind would do nothing
    controls.kindToggles = {}
    local left = 4
    for _, kind in KINDS do
        if kindCounts[kind.key] then
            local key = kind.key
            local toggle = CreateFilterButton(list, function()
                kindEnabled[key] = kindEnabled[key] == false
                SaveKinds()
                ApplyFilters()
            end)
            toggle.key = key
            toggle.label = kind.label
            local width = (string.len(kind.label) + 5) * 6 + 6
            LayoutHelpers.SetDimensions(toggle, width, FILTER_HEIGHT)
            LayoutHelpers.AtLeftTopIn(toggle, list, left, HEADER_HEIGHT + FILTER_HEIGHT)
            left = left + width + 4
            table.insert(controls.kindToggles, toggle)
        end
    end
    RefreshFilters()
end

--#endregion

local function CreateEventRow(list, index)
    local row = Bitmap(list)
    row:SetSolidColor(ROW_NONE)
    row.baseColor = ROW_NONE
    LayoutHelpers.SetDimensions(row, LIST_WIDTH - 8, ROW_HEIGHT)
    LayoutHelpers.AtLeftTopIn(row, list, 4, HEADER_HEIGHT + 2 * FILTER_HEIGHT + (index - 1) * ROW_HEIGHT)

    row.text = UIUtil.CreateText(row, '', 11, UIUtil.bodyFont, true)
    row.text:DisableHitTest()
    LayoutHelpers.AtLeftIn(row.text, row, 2)
    LayoutHelpers.AtVerticalCenterIn(row.text, row)

    row.HandleEvent = function(self, event)
        if event.Type == 'WheelRotation' then
            HandleWheel(event)
            return true
        elseif event.Type == 'MouseEnter' then
            self.hovered = true
            if not self.past then
                SetRowBackground(self, ROW_HOVER)
            end
        elseif event.Type == 'MouseExit' then
            self.hovered = false
            SetRowBackground(self, self.baseColor)
        elseif event.Type == 'ButtonPress' and event.Modifiers.Right then
            local clicked = events[self.eventIndex]
            if clicked then
                TogglePlayerOf(clicked)
            end
            return true
        elseif event.Type == 'ButtonPress' then
            local clicked = events[self.eventIndex]
            -- a replay cannot rewind, so past events only show what already happened
            if clicked and not self.past then
                SetSinglePause(math.max(0, clicked.at - settings.eventLeadIn),
                    FormatTime(clicked.at) .. ' ' .. clicked.source, self.eventIndex)
            end
            return true
        end
        return false
    end
    return row
end

local function CreateEventList()
    if EventCount() == 0 then
        return
    end
    local bg = controls.bg
    local list = Bitmap(bg)
    list:SetSolidColor(BG)
    LayoutHelpers.SetDimensions(list, LIST_WIDTH, ListHeight())
    list.Left:Set(function() return bg.Left() end)
    list.Top:Set(function() return bg.Bottom() + 2 end)
    list.Depth:Set(function() return bg.Depth() end)
    list.HandleEvent = function(self, event)
        if event.Type == 'WheelRotation' then
            HandleWheel(event)
            return true
        end
        return false
    end
    controls.list = list

    local header = Bitmap(list)
    header:SetSolidColor(ROW_NONE)
    LayoutHelpers.SetDimensions(header, LIST_WIDTH, HEADER_HEIGHT)
    LayoutHelpers.AtLeftTopIn(header, list, 0, 0)
    header.HandleEvent = function(self, event)
        if event.Type == 'ButtonPress' then
            if event.Modifiers.Right then
                listTop = nil
            else
                listCollapsed = not listCollapsed
                LayoutHelpers.SetHeight(list, ListHeight())
            end
            RefreshList()
            return true
        elseif event.Type == 'WheelRotation' then
            HandleWheel(event)
            return true
        end
        return false
    end

    controls.header = UIUtil.CreateText(header, '', 11, UIUtil.bodyFont, true)
    controls.header:DisableHitTest()
    controls.header:SetColor('ffbfbfbf')
    LayoutHelpers.AtLeftIn(controls.header, header, 6)
    LayoutHelpers.AtVerticalCenterIn(controls.header, header)

    CreateFilters(list)
    controls.rows = {}
    for i = 1, LIST_ROWS do
        controls.rows[i] = CreateEventRow(list, i)
    end
    RefreshList()
end

function Init()
    CreatePanel()
    LoadKinds()
    LoadCue()
    CreateEventList()
    UpdatePanel()
    EnsureWatching()
end
