# QShop protocol 6 fixture bodies

These protocol-body fixtures use the production packet classes at the unchanged P2-03
checkpoint `9c767dae57212f36902eb6e37f822fd97463231a`, compiled in a detached checkout
with only the fixture and Gradle test wiring added. They represent synthetic records,
never real players or saves. These are payload bodies, not platform channel framing.

The shared trade and raw-input trade bodies preserve string/integer order, UUID spelling,
UTF and raw quantity. The rich/default OpenShop and EditShop bodies exercise actual native
ItemStack and buffer codecs, tab/entry identities, fixed and floating currency rows, pricing
V2 parameters and the 24-sample history cap. The current test must both encode exactly these
bytes and decode the fixture bytes before writing them back; the rich cases assert decoded
semantics separately from byte equality. A truncated trade fixture checks safe decoder rejection.

Run each target's `qshopProtocol6Fixtures` task (also part of `check`). No Minecraft main,
world or login is started. Separate target fixtures do not assert that different loaders or
Minecraft versions are wire-interchangeable.
