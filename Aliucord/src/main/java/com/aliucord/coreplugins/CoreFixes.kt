package com.aliucord.coreplugins

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.*
import android.view.*
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.fragment.app.FragmentManager
import androidx.recyclerview.widget.*
import androidx.viewbinding.ViewBinding
import com.aliucord.Main
import com.aliucord.Utils
import com.aliucord.entities.CorePlugin
import com.aliucord.patcher.*
import com.aliucord.rx.CancellableSubscription
import com.aliucord.updater.ManagerBuild
import com.aliucord.utils.*
import com.aliucord.utils.DimenUtils.dp
import com.aliucord.utils.RxUtils.computationBuffered
import com.aliucord.utils.RxUtils.computationLatest
import com.aliucord.utils.RxUtils.subscribe
import com.aliucord.utils.RxUtils.ui
import com.aliucord.utils.ViewUtils.findViewById
import com.aliucord.wrappers.ChannelWrapper.Companion.id
import com.aliucord.wrappers.embeds.MessageEmbedWrapper
import com.aliucord.wrappers.messages.contentType
import com.aliucord.wrappers.messages.flags
import com.discord.api.auth.OAuthScope
import com.discord.api.channel.Channel
import com.discord.api.message.attachment.MessageAttachment
import com.discord.api.message.attachment.MessageAttachmentKt
import com.discord.api.message.attachment.MessageAttachmentType
import com.discord.api.message.embed.EmbedField
import com.discord.api.message.embed.EmbedType
import com.discord.api.permission.Permission
import com.discord.app.AppFragment
import com.discord.databinding.*
import com.discord.models.domain.NonceGenerator
import com.discord.models.domain.emoji.ModelEmojiCustom
import com.discord.models.domain.emoji.ModelEmojiUnicode
import com.discord.models.experiments.domain.Experiment
import com.discord.models.guild.Guild
import com.discord.restapi.RestAPIParams
import com.discord.rtcconnection.socket.io.Payloads.Protocol.ProtocolInfo
import com.discord.stores.*
import com.discord.stores.updates.ObservationDeck
import com.discord.utilities.SnowflakeUtils
import com.discord.utilities.channel.ChannelSelector
import com.discord.utilities.drawable.DrawableCompat
import com.discord.utilities.embed.EmbedResourceUtils
import com.discord.utilities.guildautomod.AutoModUtils
import com.discord.utilities.icon.IconUtils
import com.discord.utilities.images.MGImages
import com.discord.utilities.lazy.memberlist.ChannelMemberList
import com.discord.utilities.lazy.memberlist.MemberListRow
import com.discord.utilities.permissions.PermissionUtils
import com.discord.utilities.rest.RestAPI
import com.discord.utilities.time.Clock
import com.discord.utilities.time.ClockFactory
import com.discord.utilities.time.NtpClock
import com.discord.utilities.view.extensions.RecyclerViewExtensionsKt
import com.discord.utilities.viewbinding.FragmentViewBindingDelegate
import com.discord.views.OAuthPermissionViews
import com.discord.widgets.channels.list.*
import com.discord.widgets.chat.input.*
import com.discord.widgets.chat.input.autocomplete.adapter.ChatInputAutocompleteAdapter
import com.discord.widgets.chat.input.autocomplete.adapter.`ChatInputAutocompleteAdapter$setupScrollObservables$1`
import com.discord.widgets.chat.input.emoji.EmojiPickerListener
import com.discord.widgets.chat.input.emoji.WidgetEmojiPicker
import com.discord.widgets.chat.input.expression.WidgetExpressionTray
import com.discord.widgets.chat.list.CreateThreadsFeatureFlag
import com.discord.widgets.chat.list.WidgetChatList
import com.discord.widgets.chat.list.actions.`WidgetChatListActions$binding$2`
import com.discord.widgets.chat.list.adapter.*
import com.discord.widgets.chat.list.entries.*
import com.discord.widgets.chat.overlay.WidgetChatOverlay
import com.discord.widgets.guilds.contextmenu.WidgetFolderContextMenu
import com.discord.widgets.guilds.contextmenu.WidgetGuildContextMenu
import com.discord.widgets.guilds.list.*
import com.discord.widgets.home.WidgetHome
import com.discord.widgets.media.WidgetMedia
import com.discord.widgets.media.`WidgetMedia$onViewBoundOrOnResume$1`
import com.discord.widgets.settings.profile.SettingsUserProfileViewModel
import com.discord.widgets.settings.profile.WidgetEditUserOrGuildMemberProfile
import com.discord.widgets.status.WidgetForumPostStatus
import com.discord.widgets.status.WidgetForumPostStatusViewModel
import com.discord.widgets.tos.`WidgetTos$configureAgreementUI$$inlined$with$lambda$1`
import com.discord.widgets.user.usersheet.WidgetUserSheet
import com.discord.widgets.user.usersheet.WidgetUserSheetViewModel
import com.linecorp.apng.decoder.Apng
import com.lyft.kronos.KronosClock
import com.lytefast.flexinput.R
import de.robv.android.xposed.XC_MethodHook.MethodHookParam
import rx.Emitter
import rx.Observable
import rx.subjects.Subject
import j0.l.a.i.a as BaseEmitter

private const val BYPASS_SLOWMODE_PERMISSION = 1L shl 52
private const val ATTACHMENT_SPOILER_FLAG = 1 shl 3

/**
 * Contains various fixes for stock Discord that ensure "proper" behavior.
 */
internal class CoreFixes : CorePlugin(Manifest("CoreFixes")) {
    override val isHidden = true
    override val isRequired = true

    init {
        manifest.description = "Applies critical patches and fixes to ensure Aliucord functions correctly without errors"
    }

    override fun start(context: Context) {
        fixStockEmojis()
        fixAutoModEmbed()
        fixKeyboardCrash()
        fixAnimatedContent()
        fixMemberListGroups()
        fixAppBar()
        fixStickerCrash()
        fixHidingMutedThreads()
        fixHidingMutedChannels()
        fixHidingMutedDMs()
        fixPrivateChannelScroll()
        fixVoiceCodec()
        fixThreads()
        fixThreadsIcon()
        fixSlowmode()
        fixExternalLinks()
        fixClock()
        fixBioHeightLimit()
        fixUnreadForumChannels()
        fixMemoryLeak()
        fixServerIconLongPress()
        fixNewAttachmentSpoilers()
        fixNewMimeTypes()
        fixUnknownOAuthScopes()
        fixNavigationInThreads()
        fixNonce()
        fixMediaSource()
        fixTosAgreement()
    }

    private val WidgetChatList.binding by accessField<FragmentViewBindingDelegate<WidgetChatListBinding>?>($$"binding$delegate")
    private val WidgetHome.binding by accessField<FragmentViewBindingDelegate<WidgetHomeBinding>?>($$"binding$delegate")
    private val WidgetForumPostStatus.binding by accessField<FragmentViewBindingDelegate<WidgetForumPostStatusBinding>?>($$"binding$delegate")

    private var WidgetChatListAdapterEventsHandler.UserReactionHandler.host by accessField<AppFragment?>()
    private val WidgetChatListAdapterEventsHandler.UserReactionHandler.requestStream by accessField<Subject<*, *>>()
    private var WidgetForumPostStatusViewModel.appFragment by accessField<AppFragment?>()

    private var WidgetExpressionTray.emojiPickerFragment by accessField<WidgetEmojiPicker>()
    private val WidgetExpressionTray.emojiPickerListener by accessField<EmojiPickerListener?>()
    private val WidgetExpressionTray.onBackspacePressedListener by accessField<OnBackspacePressedListener>()

    private var <T : ViewBinding> FragmentViewBindingDelegate<T>.onBindingDestroy
        by accessField<(T) -> Unit>("onViewBindingDestroy")

    private val expressionTrayPickerId = Utils.getResId("expression_tray_emoji_picker_content", "id")

    private fun fixStockEmojis() = tryPatch("Fix built-in emojis") {
        // Patch to repair built-in emotes is needed because installer doesn't recompile resources,
        // so they stay in package com.discord instead of apk package name
        patcher.instead<ModelEmojiUnicode?>("getImageUri", String::class.java, Context::class.java) { param ->
            "res:///${Utils.getResId("emoji_${param.args[0]}", "raw")}"
        }
    }

    private fun fixAutoModEmbed() = tryPatch("Fix AutoMod embed crashes") {
        // Patch to fix crash when displaying newer AutoMod embed types like "Quarantined a member at username update"
        patcher.before<WidgetChatListAdapterItemAutoModSystemMessageEmbed>(
            "onConfigure",
            Int::class.javaPrimitiveType!!, ChatListEntry::class.java
        ) { (_, _: Any, autoModEntry: AutoModSystemMessageEmbedEntry) ->
            // If the channel_id embed field is missing, then just add one set to 0, it'll be displayed as null
            if (AutoModUtils.INSTANCE.getEmbedFieldValue(autoModEntry.embed, "channel_id").isNullOrEmpty()) {
                val fields = MessageEmbedWrapper(autoModEntry.embed).rawFields as ArrayList<EmbedField>

                val newField = ReflectUtils.allocateInstance(EmbedField::class.java)
                ReflectUtils.setField(newField, "name", "channel_id")
                ReflectUtils.setField(newField, "value", "0")

                fields += newField
            }
        }
    }

    private fun fixKeyboardCrash() {
        // not sure why this happens, reported on Android 15 Beta 4
        // java.lang.IllegalArgumentException: Animators cannot have negative duration: -1
        //   at android.view.ViewPropertyAnimator.setDuration(ViewPropertyAnimator.java:266)
        //   at com.discord.widgets.chat.input.SmoothKeyboardReactionHelper$Callback.onStart(SmoothKeyboardReactionHelper.kt:5)
        //   at android.view.View.dispatchWindowInsetsAnimationStart(View.java:12671)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            tryPatch("Fix keyboard animation crash on Android 15") {
                patcher.before<SmoothKeyboardReactionHelper.Callback>(
                    "onStart",
                    WindowInsetsAnimation::class.java,
                    WindowInsetsAnimation.Bounds::class.java
                ) { (param, animation: WindowInsetsAnimation) ->
                    if (animation.durationMillis < 0) param.result = param.args[1]
                }
            }
        }
    }

    private val GuildListViewHolder.GuildViewHolder.bindingGuild
        by accessField<WidgetGuildsListItemGuildBinding>()

    @Suppress("INVISIBLE_REFERENCE")
    private fun fixServerIconLongPress() = tryPatch("Fix server icon long press") {
        var pressedGuild: RecyclerView.ViewHolder? = null
        var guildHeld = false

        patcher.before<ItemTouchHelper>("findAnimation", MotionEvent::class.java) { (_, event: MotionEvent) ->
            if (mCallback !is GuildsDragAndDropCallback) return@before

            guildHeld = false
            pressedGuild = mRecyclerView.findChildViewUnder(event.x, event.y)
                ?.let(mRecyclerView::getChildViewHolder)
        }

        patcher.before<ItemTouchHelper.Callback>(
            "hasDragFlag", RecyclerView::class.java, RecyclerView.ViewHolder::class.java,
        ) { (param, _: RecyclerView, guild: RecyclerView.ViewHolder) ->
            if (guild === pressedGuild) param.result = false
        }

        patcher.before<ItemTouchHelper>(
            "select", RecyclerView.ViewHolder::class.java, Int::class.javaPrimitiveType!!,
        ) { (_, selected: RecyclerView.ViewHolder?, _: Int) ->
            if (mCallback is GuildsDragAndDropCallback && selected == null) {
                pressedGuild = null
                guildHeld = false
            }
        }

        patcher.before<RecyclerViewExtensionsKt?>(
            "ignoreCurrentTouch", RecyclerView::class.java) { (param, recyclerView: RecyclerView) ->
            val guild = pressedGuild ?: return@before
            if (guild.itemView.parent === recyclerView) {
                guildHeld = true
                param.result = null
            }
        }

        patcher.before<ItemTouchHelper>(
            "checkSelectForSwipe",
            Int::class.javaPrimitiveType!!,
            MotionEvent::class.java,
            Int::class.javaPrimitiveType!!,
        ) { (_, action: Int, _: MotionEvent, _: Int) ->
            val guild = pressedGuild ?: return@before
            if (mCallback !is GuildsDragAndDropCallback || !guildHeld ||
                action != MotionEvent.ACTION_MOVE ||
                guild !is GuildsDragAndDropCallback.DraggableViewHolder || !guild.canDrag()) return@before

            pressedGuild = null

            val ctx = guild.itemView.context as FragmentActivity
            if (guild is GuildListViewHolder.FolderViewHolder) {
                WidgetFolderContextMenu.Companion!!.hide(ctx, false)
            } else {
                WidgetGuildContextMenu.Companion!!.hide(ctx, false)
            }

            startDrag(guild)
        }
    }

    private fun patchIconU(name: String, vararg paramTypes: Class<*>) {
        patcher.patch(IconUtils::class.java.getDeclaredMethod(name, *paramTypes)) {
            it.result = (it.result as? String)
                ?.replace("?size=", "&size=")
                ?: return@patch
        }
    }

    private fun fixAnimatedContent() = tryPatch("Fix animated webps and avifs not displaying") {
        fun isAnimatableUrl(url: String) =
            url.substringBeforeLast("?").run {
                endsWith(".gif") || endsWith(".webp") || endsWith(".avif")
            }

        fun fixupMediaParams(uri: Uri, animated: Boolean = true): String {
            val filteredQueryKeys = uri.queryParameterNames.filter { it != "animated" && it != "format" }

            return uri.buildUpon()
                .clearQuery()
                .apply { filteredQueryKeys.forEach { appendQueryParameter(it, uri.getQueryParameter(it)) } }
                .appendQueryParameter("animated", animated.toString())
                .appendQueryParameter("format", "webp")
                .build()
                .toString()
        }

        // Use webp for all icons
        // I have tested with api level 28 to ensure that static webp works correctly; it is
        // still unclear why they specifically blacklisted api 28 and 29 from using static webp
        // - cilly
        patcher.instead<IconUtils>(
            "getImageExtension",
            String::class.java, Boolean::class.javaPrimitiveType!!,
        ) { (_, hash: String, animated: Boolean) ->
            if (hash.startsWith("a_") && animated) "webp?animated=true" else "webp?animated=false"
        }

        // Fixup methods that add a ?size= to the url, to replace them with &size instead since
        // we already have ?animated=... above
        run {
            patchIconU("getForGuild",
                Long::class.javaObjectType, String::class.java, String::class.java,
                Boolean::class.javaPrimitiveType!!, Int::class.javaObjectType)
            patchIconU("getBannerForGuild",
                Long::class.javaObjectType, String::class.java, Int::class.javaObjectType,
                Boolean::class.javaPrimitiveType!!)
            patchIconU("withSize", String::class.java, Int::class.javaObjectType)
        }
        patcher.after<GuildListViewHolder.GuildViewHolder>(
            "configureGuildIconImage",
            Guild::class.java, Boolean::class.javaPrimitiveType!!,
        ) { (_, guild: Guild, animated: Boolean) ->
            if (!guild.hasIcon()) return@after

            val size = IconUtils.getMediaProxySize(bindingGuild.d.layoutParams.height)
            val url = IconUtils.getForGuild(guild, null, animated) + "&size=${size}"
            MGImages.`setImage$default`(bindingGuild.d, url, size, size, false, null, null, 112, null)
        }

        // Support webp emojis by forcing every emoji to be webp
        patcher.instead<ModelEmojiCustom?>(
            "getImageUri",
            Long::class.javaPrimitiveType!!, Boolean::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!,
        ) { (_, id: Long, animated: Boolean, size: Int) ->
            "https://cdn.discordapp.com/emojis/$id.webp?size=$size&animated=$animated"
        }

        // Animate webp & avif properly in fullscreen media view
        patcher.before<WidgetMedia>(
            "getFormattedUrl",
            Context::class.java, Uri::class.java,
        ) { (param, _: Context, uri: Uri) ->
            if (!isAnimatableUrl(uri.toString())) return@before
            param.result = fixupMediaParams(uri)
        }

        // Mark webp & avif images in (inline) embeds as animated
        // This exists solely to make reduced motion have an effect on animated media
        // A caveat is that static media will also display as "GIF" under such conditions; a proper
        // fix would be to check embed.image.flags shr 5 and 1 == 1 to determine if it is animated,
        // but that would be far too complicated for this edge case
        patcher.before<EmbedResourceUtils>(
            "isAnimated",
            EmbedType::class.java, String::class.java,
        ) { (param, _: EmbedType, url: String?) ->
            if (url?.let { isAnimatableUrl(it) } == true) {
                param.result = true
            }
        }

        // Allow previews to animate when possible
        patcher.after<EmbedResourceUtils>(
            "getPreviewUrls",
            String::class.java, Int::class.java, Int::class.java, Boolean::class.java,
        ) { (params, _: String, _: Int, _: Int, animated: Boolean) ->
            @Suppress("UNCHECKED_CAST")
            val urls = (params.result as List<String>).toMutableList()

            @SuppressLint("UseKtx")
            val uri = Uri.parse(urls[0].replace("&?", "&"))
                ?.takeIf { isAnimatableUrl(it.toString()) }
                ?: return@after

            urls[0] = fixupMediaParams(uri, animated)
            params.result = urls
        }
    }

    private val ChannelMemberList.groups by accessField<Map<String, MemberListRow>>("groups")

    private fun fixMemberListGroups() = tryPatch("Fix member list groups") {
        patcher.after<ChannelMemberList>("setGroups", List::class.java, Function1::class.java) {
            groupIndices.forEach { (idx, id) -> rows[idx] = groups[id] }
        }
    }

    // Fixes erratic AppBarLayout behavior by disabling 'smooth keyboard' animation
    private fun fixAppBar() = tryPatch("Fix erratic AppBarLayout behavior by disabling 'smooth keyboard' animation") {
        patcher.instead<SmoothKeyboardReactionHelper>("install", View::class.java) {}
    }

    private fun fixStickerCrash() = tryPatch("Fix sticker crash") {
        patcher.before<Apng>(
            Int::class.javaPrimitiveType!!,
            Int::class.javaPrimitiveType!!,
            Int::class.javaPrimitiveType!!,
            Int::class.javaPrimitiveType!!,
            IntArray::class.java,
            Int::class.javaPrimitiveType!!,
            Long::class.javaPrimitiveType!!,
        ) { param ->
            val durations = param.args[4] as IntArray
            durations.forEachIndexed { index, duration ->
                if (duration <= 10) durations[index] = 100
            }
        }
    }

    private fun fixHidingMutedThreads() = tryPatch("Fix hiding muted threads with mentions") {
        patcher.after<`WidgetChannelListModel$Companion$guildListBuilder$$inlined$forEach$lambda$1$1`>("invoke") { param ->
            val builder = this.`this$0`
            val threadId = this.`$textChannel`.id
            val mentionCount = builder.`$mentionCounts$inlined`[threadId] as? Int? ?: return@after

            if (mentionCount > 0) {
                builder.`$hiddenChannelsIds$inlined` -= threadId
                param.result = false
            }
        }
    }

    private fun fixHidingMutedChannels() = tryPatch("Fix hiding muted channels with mentions") {
        @Suppress("UNCHECKED_CAST")
        patcher.after<`WidgetChannelListModel$Companion$guildListBuilder$$inlined$forEach$lambda$1$2`>("invoke") { param ->
            val builder = `this$0`
            val mentionCountMap = builder.`$mentionCounts$inlined` as Map<Long, Int>
            val threadParentMap = builder.`$threadParentMap$inlined` as Map<Long, List<Channel>>
            val channelId = `$textChannelId`
            val childThreads = threadParentMap[channelId]
            val hasMentions = `$mentionCount` > 0
            val hasChildMentions = childThreads?.any { mentionCountMap.getOrDefault(it.id, 0) > 0 } == true

            if (hasMentions || hasChildMentions) {
                builder.`$hiddenChannelsIds$inlined` -= channelId
                param.result = false
            }
        }
    }

    private fun fixHidingMutedDMs() = tryPatch("Fix hiding muted DMs with mentions") {
        patcher.after<`WidgetGuildsListViewModel$createDirectMessageItems$1`>(
            "invoke",
            Channel::class.java,
        ) { (param, channel: Channel) ->
            val hasMentions = channel.id in this.`$mentionCounts`.keys

            if (hasMentions) {
                param.result = true
            }
        }
    }

    private fun fixPrivateChannelScroll() = tryPatch("Fix private channel scroll") {
        var executed = false

        patcher.after<WidgetChannelsList>("configureUI", WidgetChannelListModel::class.java) { (_, model: WidgetChannelListModel) ->
            if (executed) return@after

            if (!model.isGuildSelected && model.items.size > 1) {
                val manager = WidgetChannelsList.`access$getBinding$p`(this).c.layoutManager as LinearLayoutManager
                if (manager.findFirstVisibleItemPosition() != 0) {
                    executed = true
                    manager.scrollToPosition(0)
                }
            }
        }
    }

    private fun fixVoiceCodec() = tryPatch("Fix VC codec") {
        patcher.before<ProtocolInfo>(
            String::class.java,
            Int::class.javaPrimitiveType!!,
            String::class.java,
        ) { (param, _: String, _: Int, mode: String) ->
            if (mode == "xsalsa20_poly1305") {
                param.args[2] = "xsalsa20_poly1305_lite_rtpsize"
            }
        }
    }

    private fun fixThreads() = tryPatch("Fix threads") {
        // Fix create private thread
        patcher.instead<ThreadDraftFormEntry>("getCanCreatePrivateThread") { true }
        patcher.after<WidgetChatListAdapterItemThreadDraftForm>("onConfigure", Int::class.javaPrimitiveType!!, ChatListEntry::class.java) {
            itemView.findViewById<TextView>("private_thread_toggle_badge").visibility = View.GONE
        }

        // Fix create thread experiment
        patcher.instead<CreateThreadsFeatureFlag.Companion>("computeIsEnabled",
            Experiment::class.java,
            Experiment::class.java,
            Guild::class.java
        ) { true }

        // Fix archived thread jumping
        patcher.before<`StoreMessagesLoader$jumpToMessage$6`<*, *>>(
            "call",
            Boolean::class.javaObjectType,
        ) { param ->
            // archived threads are not fetched by default so try to manually fetch them - Canny
            val isArchived = StoreStream.Companion!!.channels.findChannelById(`$channelId`) == null
            if (!isArchived) return@before

            val apiObservable = RestAPI.Companion!!
                .api.getChannel(`$channelId`)
                .computationBuffered().ui()
            // add fetched thread to stores for caching - Canny
            val apiSubscriber = RxUtils.createActionSubscriber<Channel>(
                onNext = { channel ->
                    val channelSelector = ChannelSelector.Companion!!.instance
                    channelSelector.dispatcher.schedule {
                        channelSelector.stream.handleThreadCreateOrUpdate(channel)
                    }
                },
                onError = logger::error
            )
            param.result = apiObservable.apply { subscribe(apiSubscriber) }
        }
    }

    private fun fixThreadsIcon() = tryPatch("Fix threads icon alignment in channel context menu") {
        fun adjustThreadIcon(rootView: View, textViewIdName: String, themed: Boolean) {
            val iconId = if (themed) {
                DrawableCompat.getThemedDrawableRes(rootView.context, R.b.ic_thread)
            } else {
                R.e.ic_thread
            }

            val icon = ContextCompat.getDrawable(rootView.context, iconId)!!.apply {
                val size = 24.dp
                setBounds(0, 0, size, size)
            }

            val textView = rootView.findViewById<TextView>(textViewIdName)
            textView.setCompoundDrawables(icon, null, null, null)
        }

        patcher.after<`WidgetChannelsListItemChannelActions$binding$2`>("invoke", View::class.java) { (_, view: View) ->
            adjustThreadIcon(
                rootView = view,
                textViewIdName = "text_action_thread_browser",
                themed = true,
            )
        }

        patcher.after<`WidgetChatListActions$binding$2`>("invoke", View::class.java) { (_, view: View) ->
            adjustThreadIcon(
                rootView = view,
                textViewIdName = "dialog_chat_actions_start_thread",
                themed = false,
            )
        }
    }

    private fun fixSlowmode() = tryPatch("Fix slowmode permissions") {
        // Patches the bypass slowmode permission checker to use the new permission instead
        patcher.instead<PermissionUtils>(
            "hasBypassSlowmodePermissions",
            Long::class.javaObjectType,
            StoreSlowMode.Type::class.java,
        ) { (_, permissions: Long?) ->
            PermissionUtils.can(Permission.ADMINISTRATOR, permissions)
                || PermissionUtils.can(BYPASS_SLOWMODE_PERMISSION, permissions)
        }

        // Configures the slowmode text indicator to show immunity status
        patcher.after<WidgetChatOverlay.TypingIndicatorViewHolder>(
            "getSlowmodeText",
            Int::class.javaPrimitiveType!!,
            Int::class.javaPrimitiveType!!,
            Boolean::class.javaPrimitiveType!!,
        ) { param ->
            // Empty only if there's no slow mode
            if (param.result == "") return@after

            val channel = StoreStream.getChannelsSelected().selectedChannel
            val permissions = StoreStream.getPermissions().permissionsByChannel[channel.id]
            if (PermissionUtils.INSTANCE.hasBypassSlowmodePermissions(permissions, StoreSlowMode.Type.MessageSend.INSTANCE)) {
                param.result = Utils.appContext.resources.getString(R.h.channel_slowmode_desc_immune)
            }
        }
    }

    // Forces app links to always open in a separate window, except for custom tab. This addresses an issue where some links are opened internally on certain ROMs
    private fun fixExternalLinks() = tryPatch("Fix app links not being handled by their respective app") {
        @Suppress("UnusedReceiverParameter")
        fun Activity.handleIntent(param: MethodHookParam) {
            val intent = param.args[0] as? Intent ?: return
            val pm = Utils.appContext.packageManager
            val handlers = pm.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
            if (handlers.isEmpty()) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        patcher.before<Activity>("startActivity", Intent::class.java, callback = Activity::handleIntent)
        patcher.before<Activity>(
            "startActivityForResult",
            Intent::class.java, Int::class.javaPrimitiveType!!, Bundle::class.java,
            callback = Activity::handleIntent
        )
    }

    private fun fixClock() = tryPatch("Fix Clock provider") {
        // Replace NTP clock with local system clock
        // SAFETY: This is safe to run directly since ClockFactory initializes before Aliucord core initializes.
        ReflectUtils.setField(ClockFactory.INSTANCE, "ntpClock", NtpClock(AndroidClock()))
    }

    private fun fixBioHeightLimit() = tryPatch("Fix user bios getting truncated to 6 lines") {
        // Unset maxLines for user profile sheet
        patcher.after<WidgetUserSheet>(
            "configureAboutMe",
            WidgetUserSheetViewModel.ViewState.Loaded::class.java,
        ) {
            val binding = WidgetUserSheet.`access$getBinding$p`(this)
            binding.g.maxLines = Int.MAX_VALUE // bio
        }

        // Unset maxLines for profile editing widget
        patcher.after<WidgetEditUserOrGuildMemberProfile>(
            "configureBio",
            SettingsUserProfileViewModel.ViewState.Loaded::class.java,
        ) {
            val binding = WidgetEditUserOrGuildMemberProfile.`access$getBinding$p`(this)
            binding.c.maxLines = Int.MAX_VALUE // bio editor input
            binding.h.maxLines = Int.MAX_VALUE // bio preview
        }
    }

    private fun fixUnreadForumChannels() = tryPatch("Fix unread forum channels") {
        patcher.before<StoreReadStates>(
            "computeUnreadIds",
            Map::class.java,
            Map::class.java,
            Map::class.java,
            Map::class.java,
            Map::class.java,
            Map::class.java,
            Long::class.javaPrimitiveType!!,
            Map::class.java,
            Map::class.java,
        )
        { param ->
            // Only check joined forum posts instead of all public posts
            val forumThreadsMap = param.args[7] as Map<Long, Channel>
            val joinedForumThreadsMap = forumThreadsMap.filter {
                StoreStream.Companion!!.threadsJoined.getJoinedThread(it.value.id) != null
            }
            param.args[7] = joinedForumThreadsMap
        }
    }

    private fun fixMemoryLeak() = tryPatch("Fix base memory leak") {
        // Patch some fragment binding onDestroy callbacks to ensure backend stuff doesn't outlive the fragment itself.
        patcher.after<WidgetForumPostStatus> {
            binding?.onBindingDestroy = { _ ->
                val vm = WidgetForumPostStatus.`access$getViewModel$p`(this)
                val handler = WidgetForumPostStatusViewModel.`access$getUserReactionHandler$p`(vm)
                handler.requestStream.onCompleted()
                vm.appFragment = null
                handler.host = null
            }
        }
        patcher.after<WidgetForumPostStatus>("onResume") {
            val vm = WidgetForumPostStatus.`access$getViewModel$p`(this)
            val handler = WidgetForumPostStatusViewModel.`access$getUserReactionHandler$p`(vm)
            vm.appFragment = this
            handler.host = this
        }
        patcher.after<WidgetChatList> {
            binding?.onBindingDestroy = { binding ->
                unsubscribeSignal.onNext(null)
                val adapter = WidgetChatList.`access$getAdapter$p`(this)
                val handler = WidgetChatListAdapterEventsHandler.`access$getUserReactionHandler$p`(
                    adapter.eventHandler as WidgetChatListAdapterEventsHandler)
                handler.requestStream.onCompleted()
                adapter.dispose()
                adapter.disposeHandlers()
                binding.b.adapter = null
                binding.b.layoutManager = null
                WidgetChatList.`access$setAdapter$p`(this, null)
            }
        }
        patcher.after<WidgetHome> {
            binding?.onBindingDestroy = { _ ->
                unsubscribeSignal.onNext(null)
            }
        }

        // Patch expression tray initializers to ensure they won't get instantiated multiple times due to activity recreation.
        patcher.before<WidgetChatInputAttachments>(
            "createAndConfigureExpressionFragment",
            FragmentManager::class.java,
            TextView::class.java,
        ) { param ->
            val flexInput = WidgetChatInputAttachments.`access$getFlexInputFragment$p`(this)
            // I'm not sure how they managed to do it, but they mixed up
            // FlexInput fragment manager with App fragment manager,
            // causing tray to get instantiated every time the main fragment loads - Canny
            param.args[0] = flexInput.childFragmentManager
        }
        patcher.before<WidgetExpressionTray>("setUpEmojiPicker") { param ->
            val fragment = childFragmentManager.findFragmentById(expressionTrayPickerId) as? WidgetEmojiPicker
            if (isRecreated && fragment != null) {
                // Manually re-set picker fragment listeners
                // since original code will always create a new picker instance - Canny
                emojiPickerFragment = fragment
                WidgetEmojiPicker.`access$setEmojiPickerListener$p`(fragment, emojiPickerListener)
                WidgetEmojiPicker.`access$setOnBackspacePressedListener$p`(fragment, onBackspacePressedListener)
                param.result = null
            }
        }

        // Patch some special Observables created with a custom emitter to ensure they respect unsubscription signals.
        patcher.instead<`ChatInputAutocompleteAdapter$setupScrollObservables$1`<*>>(
            "call",
            Emitter::class.java,
        ) { (_, emitter: Emitter<Any>) ->
            val emitter = emitter as BaseEmitter

            if (!emitter.isUnsubscribed) {
                ChatInputAutocompleteAdapter.`access$setOnScrollListener$p`(this.`this$0`, object : RecyclerView.OnScrollListener() {
                    override fun onScrolled(p0: RecyclerView, p1: Int, p2: Int) {
                        super.onScrolled(p0, p1, p2)
                        if (!emitter.isUnsubscribed) emitter.onNext(0)
                    }
                })
            }

            // SerialSubscription::set
            emitter.serial.a(CancellableSubscription {
                ChatInputAutocompleteAdapter.`access$setOnScrollListener$p`(this.`this$0`, null)
            })
        }
        patcher.instead<ObservationDeck>(
            "connectRx",
            Array<ObservationDeck.UpdateSource>::class.java,
            Boolean::class.javaPrimitiveType!!,
            Emitter.BackpressureMode::class.java,
            String::class.java,
        ) { (_, sources: Array<ObservationDeck.UpdateSource>,
                updateOnConnect: Boolean,
                backpressureMode: Emitter.BackpressureMode,
                observerName: String) ->

            // Observable.create
            val observable = Observable.o<Void?>({ emitter ->
                val emitter = emitter as BaseEmitter

                val observer = this@instead.connect(sources, updateOnConnect, observerName) {
                    if (!emitter.isUnsubscribed) {
                        emitter.onNext(null)
                    }
                }

                // SerialSubscription::set
                emitter.serial.a(CancellableSubscription {
                    observer?.let { this@instead.disconnect(it) }
                })
            }, backpressureMode)
            return@instead observable
        }
    }

    private fun fixNewAttachmentSpoilers() = tryPatch("Fix new attachment spoilers") {
        if (!ManagerBuild.hasPatches("1.5.0")) {
            logger.warn("Base app outdated, cannot patch attachment spoilers")
            return@tryPatch
        }

        // Use new attachment spoiler flag in addition to the SPOILER_ filename prefix
        patcher.after<MessageAttachment>("h") {
            val isSpoiler = it.result as Boolean
            if (isSpoiler) return@after

            it.result = ((this.flags ?: 0) and ATTACHMENT_SPOILER_FLAG) != 0
        }
    }

    private fun fixNewMimeTypes() = tryPatch("Use mime type if possible for type detection") {
        // Use new contentType field if possible for type detection
        // MessageAttachment.getType()
        patcher.before<MessageAttachment>("e") { param ->
            contentType?.let { type ->
                param.result = when (type.substringBefore('/')) {
                    "image" -> MessageAttachmentType.IMAGE
                    "video" -> MessageAttachmentType.VIDEO
                    else -> MessageAttachmentType.FILE
                }
            }
        }

        // Otherwise fallback to extension detection, in which case we add a few extra image extensions here
        patcher.instead<MessageAttachmentKt?>("a") { listOf(
            ".jpeg", ".jpg", ".gif", ".png", ".bmp", ".webp",
            ".avif", ".jfif",
        ) }
    }

    private fun fixUnknownOAuthScopes() = tryPatch("Fix unknown OAuth scopes") {
        patcher.before<OAuthPermissionViews?>(
            "a",
            TextView::class.java,
            OAuthScope::class.java,
        ) { (param, view: TextView, scope: OAuthScope) ->
            if (scope !is OAuthScope.Invalid) return@before
            view.text = scope.b()  // rawValue
            param.result = null
        }
    }

    private fun fixNavigationInThreads() = tryPatch("Force enables navigation in threads") {
        patcher.instead<WidgetChatListAdapterEventsHandler>(
            "onThreadClicked",
            Channel::class.java
        ) { (_, channel: Channel) ->
            ChannelSelector.getInstance().selectChannel(channel, null, null)
        }
    }


    private var previousNonce: Long
        get() = NonceGenerator.`access$getPreviousNonce$cp`()
        set(value) = NonceGenerator.`access$setPreviousNonce$cp`(value)

    private fun fixNonce() = tryPatch("Fixes incorrect date in nonce generator") {
        patcher.instead<NonceGenerator.Companion>("computeNonce",
            Clock::class.java
        ) {
            var currentTime = System.currentTimeMillis() - SnowflakeUtils.DISCORD_EPOCH shl 22
            if (currentTime <= previousNonce) currentTime = previousNonce + 1
            previousNonce = currentTime
            return@instead currentTime
        }
    }

    private fun fixMediaSource() = tryPatch("Replaces proxy URL's in media view with CDN versions of it") {
        patcher.before<`WidgetMedia$onViewBoundOrOnResume$1`<*, *>>(
            WidgetMedia::class.java,
            Uri::class.java,
            Uri::class.java,
            String::class.javaObjectType,
            String::class.javaObjectType
        ) { param ->
            // Using download uri for both source uri and download uri is preferable
            // because only download uri contains the required timestamp and signature queries - Canny
            val uri = param.args[2] as Uri
            if (uri.authority != "media.discordapp.net") return@before
            val filteredQueryKeys = uri.queryParameterNames.filter { it != "format" && it != "width" && it != "height" && it != "quality" && it != "size" }
            val newUri = uri.buildUpon()
                .authority("cdn.discordapp.com")
                .clearQuery()
                .apply { filteredQueryKeys.forEach { appendQueryParameter(it, uri.getQueryParameter(it)) } }
                .build()
            param.args[1] = newUri
            param.args[2] = newUri
        }
    }

    private fun fixTosAgreement() = tryPatch("Fixes faulty ToS agreement click handler") {
        patcher.instead<`WidgetTos$configureAgreementUI$$inlined$with$lambda$1`>("onClick", View::class.java) {
            RestAPI.Companion!!.api.userAgreements(RestAPIParams.UserAgreements.Companion!!.agree()).computationLatest().subscribe {
                Utils.mainThread.post { `this$0`.requireActivity().finish() }
            }
        }
    }

    private fun tryPatch(label: String, block: () -> Unit) {
        try {
            block()
        } catch (e: Throwable) {
            Main.logger.error("Failed to apply patch: \"$label\"", e)
        }
    }
}

private class AndroidClock : KronosClock {
    override fun a(): Long = System.currentTimeMillis()

    override fun b(): Long = SystemClock.elapsedRealtime()
}
