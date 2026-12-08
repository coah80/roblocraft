local dialog = workspace:WaitForChild("Guide"):WaitForChild("Dialog")
dialog.DialogChoiceSelected:Connect(function(player, choice)
    print("DialogChoiceSelected", player.Name, choice.UserDialog, #dialog:GetCurrentPlayers())
end)
