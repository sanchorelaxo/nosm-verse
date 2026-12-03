// Ariadne Bracelet Script - OpenSimulator Edition
// Uses osAvatarPlayAnimation for reliable animation playback (no permission needed)
// Requires OSSL functions enabled in OpenSim.ini

float gSensorRange = 196.0;
float gSoundVolume = 0.8;

// Current animation tracking
string curr_anim = "";

// ---- Ariadne session state (worn-item persistence) -------------------------
integer G_STATE_CH = -687687;  // dedicated controller <-> bracelet handshake
string gState = "";            // current session: A1|<ssid>|<node>|<user>
// Reserved for future session metadata: a notecard named "state" in this object's inventory.

// Give one item from this object's Content tab. llGiveInventory fails silently
// when the item is absent, which looks exactly like a broken delivery, so name
// the missing item to the owner instead of doing nothing.
integer giveItem(string item, string what) {
    if (llGetInventoryType(item) == INVENTORY_NONE) {
        llSay(0, "[BRACELET DEBUG] missing " + what + " in bracelet contents: " + item);
        llInstantMessage(llGetOwner(), "The bracelet has no " + what + " named '"
            + item + "' in its Content tab. Ask the operator to add it.");
        return FALSE;
    }
    llGiveInventory(llGetOwner(), item);
    return TRUE;
}

assignSL(string type, string name, string val) {
    list valOpts = llParseString2List(val, ["|"], []);
    key owner = llGetOwner();

    if (type == "SLAnimation") {
        // Extract the animation name (first part before |)
        string animName = llList2String(valOpts, 0);
        llSay(0, "[BRACELET DEBUG] SLAnimation: name=" + name + ", animName=" + animName);
        
        // Stop current animation if playing
        if (curr_anim != "") {
            llSay(0, "[BRACELET DEBUG] Stopping previous animation: " + curr_anim);
            osAvatarStopAnimation(owner, curr_anim);
        }
        
        // Play new animation using OSSL function (no permission needed!)
        llSay(0, "[BRACELET DEBUG] Playing animation via osAvatarPlayAnimation: " + animName);
        osAvatarPlayAnimation(owner, animName);
        curr_anim = animName;
        jump out;
    }

    if (type == "SLBodypart") {
        if (giveItem(name, "body part")) {
            llInstantMessage(owner, name + " has been added to your inventory. "
                + "Drag it to appropriate area on your avatar to wear it.");
        }
        jump out;
    }

    if (type == "SLSound") {
        llSetSoundQueueing(TRUE);
        llSetSoundRadius(gSensorRange);
        // val contains the sound UUID
        llSay(0, "[BRACELET DEBUG] Playing sound: " + name + " (UUID: " + val + ")");
        llTriggerSound(val, gSoundVolume);
        jump out;
    }

    if (type == "SLObject") {
        if (giveItem(name, "object")) {
            llInstantMessage(owner, name + " has been added to your inventory. "
                + "Drag it to the ground to rez it");
        }
        jump out;
    }

    if (type == "SLHud") {
        if (giveItem("hud " + name, "HUD")) {
            llInstantMessage(owner, "The " + name + " HUD has been added to your inventory. "
                + "Please attach it to the " + val + " of your display.");
        }
        jump out;
    }

    if (type == "SLPackage") {
        if (giveItem("crate " + name, "crate")) {
            llInstantMessage(owner, "The " + name + " crate has been added to your inventory. "
                + "Drag it to the ground to rez it, and right-click to open it.");
        }
        jump out;
    }

    if (type == "SLAction") {
        vector dest = (vector)("<" + llList2String(llParseString2List(val, ["|"], []), 1) + ">");
        do {
            llPushObject(owner, (dest - llGetPos()) * (llVecDist(llGetPos(), dest)), ZERO_VECTOR, FALSE);
            llMoveToTarget(dest, 0.05);
        } while (llVecDist(dest, llGetPos()) > 40.0);
        llMoveToTarget(dest, 0.05);
        llSleep(0.25);
        llStopMoveToTarget();
        jump out;
    }

    if (type == "SLParticleSystem") {
        // A bounded burst on the attachment. val may carry a texture UUID.
        key tex = (key)val;
        list rules = [
            PSYS_PART_FLAGS, PSYS_PART_INTERP_COLOR_MASK
                | PSYS_PART_INTERP_SCALE_MASK | PSYS_PART_EMISSIVE_MASK,
            PSYS_SRC_PATTERN, PSYS_SRC_PATTERN_EXPLODE,
            PSYS_PART_START_COLOR, <1.0, 1.0, 1.0>,
            PSYS_PART_END_COLOR, <1.0, 1.0, 1.0>,
            PSYS_PART_START_ALPHA, 1.0,
            PSYS_PART_END_ALPHA, 0.0,
            PSYS_PART_START_SCALE, <0.15, 0.15, 0.0>,
            PSYS_PART_END_SCALE, <0.03, 0.03, 0.0>,
            PSYS_PART_MAX_AGE, 1.5,
            PSYS_SRC_MAX_AGE, 2.0,
            PSYS_SRC_BURST_RATE, 0.05,
            PSYS_SRC_BURST_PART_COUNT, 1,
            PSYS_SRC_BURST_RADIUS, 1.0,
            PSYS_SRC_BURST_SPEED_MIN, 0.5,
            PSYS_SRC_BURST_SPEED_MAX, 1.5
        ];
        if (tex != NULL_KEY) {
            rules += [PSYS_SRC_TEXTURE, tex];
        }
        llParticleSystem(rules);
        jump out;
    }

    if (type == "SLLandmark") {
        if (giveItem(name, "landmark")) {
            llInstantMessage(owner, "The " + name + " landmark has been added to your inventory.");
        }
        jump out;
    }

    if (type == "SLTexture") {
        if (giveItem(name, "texture")) {
            llInstantMessage(owner, "The " + name + " texture has been added to your inventory.");
        }
        jump out;
    }

    if (type == "SLClothing") {
        if (giveItem(name, "clothing item")) {
            llInstantMessage(owner, "The " + name + " apparel item has been added to your inventory.");
        }
        jump out;
    }

    if (type == "SLNotecard") {
        if (giveItem(name, "notecard")) {
            llInstantMessage(owner, "The " + name + " notecard has been added to your inventory.");
        }
        jump out;
    }

    @out;
}

default {
    attach(key id) {
        if (id == NULL_KEY && curr_anim != "") {
            // Detached - stop any running animation
            osAvatarStopAnimation(llGetOwner(), curr_anim);
            curr_anim = "";
        } else if (id != NULL_KEY) {
            llResetScript();
        }
    }

    state_entry() {
        string desc = llGetObjectDesc();
        llSay(0, "[BRACELET DEBUG] Bracelet initialized (OpenSimulator OSSL version)");
        llListen(603, "", NULL_KEY, "");  // Asset delivery channel
        llListen(0, "", llGetOwner(), ""); // Owner chat for commands
        llListen(G_STATE_CH, "", NULL_KEY, ""); // controller state handshake

        // Self-restore on first rez: adopt a session the description already
        // carries (e.g. after a script reset), otherwise start with none.
        if (llGetSubString(desc, 0, 2) == "A1|") {
            gState = desc;
            llSay(0, "[BRACELET DEBUG] restored session from description: " + desc);
        } else {
            gState = "";
        }
    }

    listen(integer ch, string name, key id, string msg) {
        if (ch == 603) {
            if (llSubStringIndex(msg, "~") > -1) {
                llSay(0, "[BRACELET DEBUG] Received on ch 603: " + msg);
                list parts = llParseString2List(msg, ["~"], []);
                string iKey = llList2String(parts, 0);
                string itype = llList2String(parts, 1);
                string iname = llList2String(parts, 2);
                string ival = llList2String(parts, 3);
                
                // Check if this message is for us (owner or "avatar" target)
                if ((string)llGetOwner() == iKey || iKey == llKey2Name(llGetOwner()) || iKey == "avatar") {
                    llSay(0, "[BRACELET DEBUG] Processing asset: type=" + itype + ", name=" + iname);
                    assignSL(itype, iname, ival);
                }
            } else if (llSubStringIndex(msg, "reset") > -1) {
                llSay(0, "[BRACELET DEBUG] Reset command received");
                if (curr_anim != "") {
                    osAvatarStopAnimation(llGetOwner(), curr_anim);
                    curr_anim = "";
                }
                llResetScript();
            }
        }
        
        if (ch == G_STATE_CH) {
            if (llSubStringIndex(msg, "BQ|") == 0) {
                // The controller asks whether we hold an active session.
                string requester = llGetSubString(msg, 3, -1);
                llRegionSayTo((key)requester, G_STATE_CH, "BS|" + gState);
                llSay(0, "[BRACELET DEBUG] answered state query with '" + gState + "'");
            } else if (llSubStringIndex(msg, "BW|") == 0) {
                // The controller pushes a new session for us to keep.
                gState = llGetSubString(msg, 3, -1);
                llSetObjectDesc(gState);
                llSay(0, "[BRACELET DEBUG] stored session: " + gState);
            } else if (llSubStringIndex(msg, "BC|") == 0) {
                // The controller asks us to forget the session: a reset/hardreset
                // must truly break the run, not hand the stale node back on boot.
                gState = "";
                llSetObjectDesc("");
                llSay(0, "[BRACELET DEBUG] cleared session on controller request");
            }
        }

        if (ch == 0) {
            // Handle owner chat commands (e.g., "chose:XX")
            if (llSubStringIndex(msg, "chose:") == 0) {
                string thisOpt = llGetSubString(msg, 6, 7);
                llSay(0, thisOpt);
                llSay(687686, "option=" + thisOpt);
            }
        }
    }
}
