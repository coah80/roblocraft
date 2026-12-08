# Replication

New instances arrive with the final properties, attributes and tags from that server frame. Added-events and `WaitForChild` resumes wait until the complete subtree and its references are available, including when the data spans packets. Later updates fire the normal property, attribute and tag signals. Server remotes follow the frame data they reference.

`EnvCli --client` runs independent server and client VMs through the replication serializer. `--client-only` runs a local environment without a server. Physics ownership and collision require Minecraft.

The original example in `examples/replication` prints `created true 1`, then `updated 2`.

Roblox's current [replication documentation](https://create.roblox.com/docs/scripting/attributes#replication-order) does not promise general ordering between property changes and remotes. Roblocraft retains the explicit frame ordering required for these game ports.

Legacy body movers on replicated parts bind to the owning client's native physics body. Native pose updates keep the Luau touch mirror current without creating a local CFrame override. `Touched` works with `CanCollide=false` against anchored and unanchored parts when `CanTouch` is enabled.
