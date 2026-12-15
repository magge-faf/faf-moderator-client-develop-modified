local ReplayPausePointsOriginalCreateUI = CreateUI
function CreateUI(isReplay)
    ReplayPausePointsOriginalCreateUI(isReplay)
    if isReplay then
        import('/mods/ReplayPausePoints/modules/pausepoints.lua').Init()
    end
end
