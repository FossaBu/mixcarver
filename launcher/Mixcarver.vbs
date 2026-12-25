' Starts Mixcarver without a console window.
Set fso = CreateObject("Scripting.FileSystemObject")
dir = fso.GetParentFolderName(WScript.ScriptFullName)
Set sh = CreateObject("WScript.Shell")
sh.CurrentDirectory = dir
sh.Run """" & dir & "\runtime\bin\javaw.exe"" -Dsun.java2d.uiScale.enabled=true -jar """ & dir & "\Mixcarver.jar""", 0, False
