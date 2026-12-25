package org.wepo2021.office.feature.auth

import org.wepo2021.office.designsystem.i18n.WeLang

data class LegalDoc(val title: String, val body: String)

/**
 * 三份协议文本依据维科生态协会（WEPO）官网 wepo2021.org 公布的
 * 《用户协议》《隐私政策》《儿童隐私保护声明》（最近更新：2026 年 8 月）编写，
 * 并结合「维科办公」客户端的实际功能（聊天、审批、公告、考勤、云盘、实时同步与推送等）作出补充说明。
 */
fun legalDocuments(language: WeLang): List<LegalDoc> = when (language) {
    WeLang.Zh -> listOf(
        LegalDoc(
            title = "用户协议",
            body = """
                维科生态协会（WEPO，Weco Ecology Protection Organization，以下简称「本会」）《用户协议》
                最近更新：2026 年 8 月

                本协议是您与本会就使用「维科办公」客户端及相关服务（含 wepo2021.org 官方网站与办公系统，以下统称「本服务」）所订立的约定。请您在使用前仔细阅读并充分理解本协议全部条款，特别是涉及责任限制、账号冻结与争议解决的条款。

                一、协议的接受与生效
                01 当您访问、登录或使用本服务的任何功能时，即表示您已充分阅读、理解并同意本协议全部条款。
                02 若您不同意本协议任何内容，请立即停止使用本服务。
                03 本会可能适时修订本协议，修订后的条款自公布或客户端提示之日起生效，继续使用即视为接受修订。
                04 本服务面向本会工作人员、注册志愿者、国际会员及经授权的合作方开放，账号由本会或所在组织管理员开通与维护。

                二、服务内容
                01 本服务提供组织通讯录、即时通讯、好友与群组、审批、公告与通知、考勤打卡、日程与会议、文档与云盘、工作台应用等办公协作功能，以及协会介绍、项目展示、新闻资讯、研究报告、志愿者申请与联系咨询等非营利信息服务。
                02 本服务所有科普与项目内容仅供学习与参考，不构成任何专业建议、承诺或要约。
                03 本会保留在不另行通知的情况下调整、暂停或终止部分功能的权利；因维护、升级、安全加固或不可抗力导致的服务中断，本会将尽力提前告知。
                04 为保障服务安全与一致性，客户端可能要求您升级到新版本；强制升级期间，旧版本可能无法继续使用。

                三、账号、身份与安全
                01 您应使用真实、准确、完整的身份信息注册或接受账号开通，并对所提交内容承担相应责任；若提交虚假信息或冒用他人身份，本会有权取消相关资格并保留进一步处理的权利。
                02 您应妥善保管账号密码、短信验证码与登录设备，不得转借、出租或共享给他人。通过您账号完成的操作视为您本人的行为。
                03 您可以在客户端「我的—登录设备」中查看已登录设备，并下线其他设备；发现账号异常请立即修改密码并联系管理员。
                04 您理解并同意，本服务采用端到端加密等技术保护会话内容，您应妥善保管本机与加密密钥备份，因您主动泄露密钥导致的损失由您自行承担。
                05 账号被冻结时，客户端会展示冻结原因、处理部门与相关说明，您可按提示联系处理部门；处理完成后重新登录即可恢复使用。

                四、用户行为规范
                01 您承诺不利用本服务从事任何违反中华人民共和国法律法规及所在地区适用法律的行为。
                02 不得发布或传播虚假、诽谤、侮辱、淫秽、暴力、恐怖或煽动仇恨的内容，不得骚扰、欺诈他人或侵犯他人合法权益。
                03 不得以任何技术手段干扰、攻击、爬取或以不合理负荷影响本服务及其服务器的正常运行，不得尝试绕过权限、探测他人数据或干扰安全机制。
                04 不得冒用本会名义开展活动，或将本会标识用于与本会无关的商业宣传。
                05 不得利用本服务存储、传输法律法规禁止的信息，或从事任何危害网络安全的活动。

                五、知识产权
                01 本服务中的文字、图片、标识、版式设计、软件、研究报告与其他内容，其著作权及其他合法权益归本会或相应权利人所有。
                02 为学习、研究与公益传播目的，您可以合理引用公开内容，但须注明出处「维科生态协会 WEPO」。
                03 未经本会书面许可，任何人不得将本服务内容用于商业用途，或擅自修改、汇编、再发布。

                六、内容与数据
                01 您在会话、审批、公告、云盘、考勤等模块提交的内容归您或本会所有。为提供消息同步、离线送达、通知提醒与安全审计等能力，服务端需要存储与传输这些内容。
                02 您应确保上传、发送的内容来源合法，不侵犯他人知识产权、隐私权等合法权益。
                03 您理解并同意，管理员基于组织管理需要，可在权限范围内对相关数据进行管理、备份与审计。

                七、内容免责
                01 本会基于公开可验证的科学数据与实际情况产出内容，但不对内容的绝对准确性、完整性与时效性作出担保。
                02 本服务可能包含指向第三方网站或服务的链接，本会对第三方的内容与隐私实践不承担责任。
                03 因您的使用行为、设备故障、网络故障、不可抗力或第三方攻击等原因造成的损失，本会在法律允许范围内免责。

                八、未成年人使用
                01 未满十八周岁的用户应在监护人陪同下阅读本协议，并在监护人指导下使用本服务。
                02 本服务主要面向本会成员与青年志愿者，不面向未满十四周岁的儿童独立提供服务；儿童个人信息的处理另行适用本会《儿童隐私保护声明》。

                九、协议的变更与终止
                01 本会有权基于法律法规变化、业务调整或技术升级修订本协议，并在本服务内公布。
                02 若您严重违反本协议或相关管理制度，本会有权冻结、限制或终止向您提供全部或部分服务。
                03 协议部分条款被认定无效，不影响其余条款的效力。

                十、法律适用与争议解决
                01 本协议的订立、执行与解释，以及争议的解决，均适用中华人民共和国法律。
                02 因本协议产生的争议，双方应首先友好协商解决；协商不成的，任何一方均可向本会所在地有管辖权的人民法院提起诉讼。
                03 国际化业务表述严格遵循相关规范，本会不对任何国家、地区或机构的政治立场作表态。

                十一、联系我们
                维科生态协会（WEPO）总部：重庆市两江新区兴盛大道33号内
                电子邮箱：contact@wepo2021.org
                联系电话：+86 023-8616-1804
                国际事务：international@wepo2021.org
                官方网站：https://wepo2021.org
                © 2021–2026 维科生态协会 WEPO · 保留所有权利
            """.trimIndent(),
        ),
        LegalDoc(
            title = "隐私政策",
            body = """
                维科生态协会（WEPO）《隐私政策》
                最近更新：2026 年 8 月

                本政策说明维科生态协会（WEPO，以下简称「本会」）如何收集、使用、存储与保护您在使用「维科办公」客户端及 wepo2021.org 官方网站（以下统称「本服务」）过程中提供的个人信息。我们深知个人信息对您的重要性，并遵循合法、正当、必要与诚信原则处理您的信息。

                一、我们收集的信息
                01 您主动提供的信息：注册或由管理员开通账号时提供的姓名、部门、职务、工号、手机号、电子邮箱、头像等资料；您在使用会话、审批、公告、考勤、云盘、日程等功能时主动提交的文字、图片、文件、位置与表单内容；通过「联系我们」「参与进来」等页面提交的姓名、电子邮箱、主题与留言内容。
                02 自动收集的技术信息：设备名称、设备型号、操作系统、客户端版本、访问时间、来源页面与页面停留时长等访问与运行日志。
                03 通过 Cookie 及同类技术收集的匿名统计数据（仅限网站），用于了解整体访问情况并持续改进服务。
                04 为保障消息实时送达与账号安全，我们会记录登录设备列表、会话标识与必要的连接状态信息。
                05 我们不会收集与所提供服务无关的个人信息，也不会主动收集您的生物识别信息、家庭财产信息等敏感个人信息。

                二、信息的使用方式
                01 用于身份识别、权限校验、消息同步与离线送达、通知提醒、考勤记录与组织协作。
                02 回复您的咨询、合作洽谈与志愿者申请，并就可能的项目协作与您取得联系。
                03 改进服务内容、功能与无障碍访问体验，统计匿名访问数据以优化服务。
                04 用于故障排查、安全审计与风险防控；在法律法规要求或为保护本会、用户合法权益的必要时，配合相关程序。
                05 我们不会将您的个人信息用于广告投放或商业营销，也不会出售您的个人信息。

                三、信息的共享与披露
                01 本会为非营利公益组织，不会出售、出租或以任何形式交易您的个人信息。
                02 除下列情形外，我们不会向第三方披露您的信息：获得您的明确同意；法律法规或主管部门强制要求；为保护本会及用户合法权益所必需。
                03 为提供技术服务（如服务器托管、邮件投递、更新分发），我们可能委托第三方处理必要数据，但会要求其遵守同等的保密与安全义务。
                04 您在本会内部组织架构中提交的信息，会在组织管理所需范围内向有权限的管理员展示。

                四、Cookie 与同类技术
                01 我们使用必要的 Cookie 保障网站基础功能，并使用统计类 Cookie 了解匿名访问情况。
                02 您可以通过浏览器设置拒绝或删除 Cookie；拒绝后网站核心内容仍可正常访问，但部分功能体验可能受限。
                03 首次访问网站时我们会通过弹窗征求您的同意，您的选择会被本地记录，可随时清除浏览器数据后重新选择。
                04 在线客服使用会话级随机标识符关联您的咨询对话：该标识符仅存储于当前标签页（关闭即失效），我们不采集设备指纹，也不进行跨会话追踪。

                五、设备权限与调用说明
                01 定位权限：仅在您使用考勤打卡、外勤签到等与位置相关的功能时读取位置信息；非外勤打卡需要携带真实经纬度。拒绝授权后相关功能不可用，但不影响浏览与其他功能。
                02 相机与相册权限：仅在您主动拍照、扫码、更换头像、发送图片或上传文件时启用。
                03 麦克风权限：仅在您主动录制语音、发起或接听语音/视频通话时启用。
                04 通知权限：用于向您推送新消息、审批、公告、更新提醒与账号状态通知；您可随时在系统设置中关闭。
                05 您可以在系统设置中管理上述权限，撤回授权不影响撤回前基于授权已进行的处理。

                六、数据存储与安全
                01 您的信息以结构化文本形式存储于本会服务器，我们采取访问控制、传输加密（HTTPS/WSS）与端到端加密等技术措施加以保护。
                02 登录凭据保存在系统加密存储中；日志与错误提示不包含登录凭据、完整手机号与密码。
                03 我们将在达成使用目的所必需的期限内保留您的信息，超出期限后予以删除或匿名化处理；法律法规另有规定的除外。
                04 尽管我们已采取合理安全措施，但互联网传输无法保证绝对安全，请您理解并注意自我保护，妥善保管账号密码与加密密钥备份。

                七、您的权利
                01 您有权查询、复制本会所持有的与您相关的个人信息；在客户端「我的—编辑资料」中可查看并更正您的姓名、头像、邮箱等资料。
                02 您有权更正不准确的信息，或要求删除您的个人信息、撤回此前作出的同意；撤回同意不影响此前基于同意已进行的处理。
                03 您可以在客户端查看并下线其他登录设备、修改密码、退出登录并清除本地凭据。
                04 您可通过本政策末尾或官网「联系我们」页面提交请求，我们将在核实身份后于合理期限内响应。
                05 如您对个人信息处理有异议，也可向所在组织的信息化管理部门或有关监管部门反映。

                八、未成年人信息保护
                01 本会高度重视未成年人个人信息保护，未满十四周岁儿童的信息处理遵循本会《儿童隐私保护声明》。
                02 我们不会主动向儿童收集超出服务必需范围的个人信息，亦不会将儿童信息用于商业营销。
                03 若发现在未取得监护人同意的情况下收集了儿童个人信息，我们将尽快删除相关数据。

                九、政策更新
                01 本政策可能因法律法规变化或服务调整而更新，更新后的版本将在本服务内公布并注明更新日期。
                02 若更新涉及您的实质性权利变化，我们将通过网站显著位置或客户端提示等方式予以告知。
                03 如您对本政策有任何疑问，请联系 contact@wepo2021.org。

                十、联系我们
                维科生态协会（WEPO）总部：重庆市两江新区兴盛大道33号内
                电子邮箱：contact@wepo2021.org
                联系电话：+86 023-8616-1804
                国际事务：international@wepo2021.org
                官方网站：https://wepo2021.org
                © 2021–2026 维科生态协会 WEPO · 保留所有权利
            """.trimIndent(),
        ),
        LegalDoc(
            title = "儿童隐私保护声明",
            body = """
                维科生态协会（WEPO）《儿童隐私保护声明》
                最近更新：2026 年 8 月

                本声明专门说明维科生态协会（WEPO，以下简称「本会」）如何处理未满十四周岁儿童（以下简称「儿童」）的个人信息，是对本会《隐私政策》的补充。本会主要面向青年群体开展生态保护科普与志愿实践，未将商业服务作为目标，不针对儿童进行画像与定向推送。

                一、声明的适用范围
                01 本声明适用于本会网站、线上活动报名、线下项目实践以及「维科办公」客户端中涉及儿童个人信息处理的全部场景。
                02 本会主要面向青年群体开展生态保护科普与志愿实践，不面向未满十四周岁的儿童独立提供办公或商业服务。
                03 如本声明与《隐私政策》不一致，涉及儿童个人信息处理的部分以本声明为准。

                二、我们收集的儿童信息
                01 我们仅收集开展科普教育、活动报名、安全保障与组织管理所必需的儿童信息，如姓名、年龄、性别、监护人联系方式、所在学校或组织等。
                02 我们不会主动收集儿童的生物识别信息、精确位置信息、家庭财产信息等敏感个人信息；考勤定位等客户端功能仅在获得监护人同意且为组织管理所必需时使用。
                03 若确需收集超出必要范围的信息，我们将事先征得监护人的单独同意。

                三、监护人同意
                01 儿童参与本会线上线下活动或使用本服务，须由其父母或其他监护人完成报名、阅读本声明并提供明确同意。
                02 监护人应确保所提交信息的真实性，并有权随时撤回此前作出的同意。
                03 若本会发现或在未取得监护人同意的情况下收集了儿童个人信息，将尽快删除相关信息，并停止相关处理。

                四、儿童信息的使用与共享
                01 儿童信息仅用于活动组织、安全保障、必要联络、组织协作与项目复盘记录，不作任何商业营销用途。
                02 除法律法规要求或为保护儿童人身安全所必需外，我们不会向任何第三方披露儿童信息。
                03 因活动或宣传需要使用儿童影像资料时，我们将事先告知用途并取得监护人的明确同意。
                04 我们不会将儿童信息用于自动化决策或定向推送。

                五、监护人的权利
                01 监护人有权查询、复制、更正本会所持有的被监护人个人信息。
                02 监护人有权要求删除被监护人的个人信息，或撤回此前作出的同意。
                03 监护人可通过 contact@wepo2021.org 提交请求，我们将在核实身份后于合理期限内处理。
                04 监护人也可联系所在组织的信息化管理部门，协助处理与账号相关的信息查询、更正与删除请求。

                六、联系我们
                01 如您对本声明有任何疑问、意见或投诉，欢迎通过本会「联系我们」页面或下述方式与我们取得联系。
                02 电子邮箱：contact@wepo2021.org
                03 联系电话：+86 023-8616-1804
                04 协会总部：重庆市两江新区兴盛大道33号内
                05 本会将在收到请求后于合理期限内予以响应，并持续完善儿童个人信息保护措施。
                © 2021–2026 维科生态协会 WEPO · 保留所有权利
            """.trimIndent(),
        ),
    )

    WeLang.En -> listOf(
        LegalDoc(
            title = "User Agreement",
            body = """
                Weco Ecology Protection Organization (WEPO) — User Agreement
                Last updated: August 2026

                This agreement is entered into between you and WEPO regarding your use of the WEPO Office app and related services (including the official website wepo2021.org and office systems, collectively the "Services"). Please read all terms carefully before use, especially those on limitation of liability, account freezing and dispute resolution.

                1. Acceptance and effectiveness
                01 By accessing, signing in to or using any function of the Services, you confirm that you have read, understood and agreed to all terms of this agreement.
                02 If you do not agree with any part of this agreement, please stop using the Services immediately.
                03 WEPO may revise this agreement from time to time. Revised terms take effect when published or notified in the app, and continued use constitutes acceptance.
                04 The Services are provided to WEPO staff, registered volunteers, international members and authorized partners. Accounts are created and maintained by WEPO or your organization's administrators.

                2. Service content
                01 The Services provide an organization directory, instant messaging, friends and groups, approvals, announcements and notifications, attendance check-in, schedules and meetings, documents and cloud drive, workbench applications, as well as non-profit information services such as association introductions, project showcases, news, research reports, volunteer applications and contact inquiries.
                02 All educational and project content is for learning and reference only and does not constitute professional advice, a commitment or an offer.
                03 WEPO reserves the right to adjust, suspend or terminate some functions without prior notice. We will try to give advance notice of interruptions caused by maintenance, upgrades, security hardening or force majeure.
                04 To keep the Services secure and consistent, the app may require you to upgrade. During a required upgrade, older versions may stop working.

                3. Account, identity and security
                01 You shall register or accept an account with true, accurate and complete information and bear responsibility for what you submit. If you submit false information or impersonate others, WEPO may cancel your eligibility and reserve further action.
                02 Keep your password, SMS codes and signed-in devices safe. Do not lend, rent or share your account. Actions performed through your account are deemed yours.
                03 You can view signed-in devices in Me — Signed-in devices and sign out other devices. If you notice anything unusual, change your password and contact your administrator immediately.
                04 You understand that the Services protect chats with end-to-end encryption where enabled. Keep your device and key backup safe; losses caused by your own disclosure of keys are your responsibility.
                05 If your account is frozen, the app shows the reason, the responsible department and related notes. You may contact that department as instructed and sign in again once resolved.

                4. Acceptable use
                01 You agree not to use the Services for anything that violates the laws of the People's Republic of China or the laws applicable in your region.
                02 Do not post or spread false, defamatory, insulting, obscene, violent, terrorist or hate-inciting content; do not harass or defraud others or infringe their rights.
                03 Do not interfere with, attack, scrape or overload the Services, attempt to bypass permissions, probe other people's data or disrupt security mechanisms.
                04 Do not use WEPO's name for activities or use its marks for commercial promotion unrelated to WEPO.
                05 Do not use the Services to store or transmit information prohibited by law or to engage in any activity that endangers cybersecurity.

                5. Intellectual property
                01 Copyright and other lawful rights in text, images, marks, layouts, software, research reports and other content belong to WEPO or the respective rights holders.
                02 You may reasonably quote public content for study, research and non-profit sharing, provided you credit "Weco Ecology Protection Organization (WEPO)".
                03 Without WEPO's written permission, no one may use the content commercially or modify, compile or republish it.

                6. Content and data
                01 Content you submit in chats, approvals, announcements, cloud drive and attendance belongs to you or WEPO. To provide message sync, offline delivery, notifications and security auditing, the server needs to store and transmit such content.
                02 You shall ensure that content you upload or send is lawful and does not infringe others' intellectual property, privacy or other rights.
                03 You understand that administrators may, within their authority and as needed for organization management, manage, back up and audit relevant data.

                7. Disclaimers
                01 WEPO produces content based on publicly verifiable scientific data and actual circumstances but does not guarantee absolute accuracy, completeness or timeliness.
                02 The Services may contain links to third-party websites or services. WEPO is not responsible for their content or privacy practices.
                03 To the extent permitted by law, WEPO is not liable for losses caused by your use, device or network failures, force majeure or third-party attacks.

                8. Minors
                01 Users under 18 should read this agreement with a guardian and use the Services under their guidance.
                02 The Services mainly serve WEPO members and young volunteers and are not offered directly to children under 14. Processing of children's personal information follows WEPO's Children's Privacy Statement.

                9. Changes and termination
                01 WEPO may revise this agreement due to legal changes, business adjustments or technical upgrades and publish it in the Services.
                02 If you seriously violate this agreement or related rules, WEPO may freeze, restrict or terminate all or part of the Services.
                03 If any provision is held invalid, the remaining provisions remain in effect.

                10. Governing law and disputes
                01 The formation, performance, interpretation and dispute resolution of this agreement are governed by the laws of the People's Republic of China.
                02 Disputes shall first be resolved through friendly negotiation; failing that, either party may sue in a competent court where WEPO is located.
                03 International business descriptions strictly follow relevant norms; WEPO does not take a position on the political stance of any country, region or organization.

                11. Contact us
                WEPO Headquarters: No. 33 Shengxing Avenue, Liangjiang New Area, Chongqing, China
                Email: contact@wepo2021.org
                Phone: +86 023-8616-1804
                International affairs: international@wepo2021.org
                Website: https://wepo2021.org
                © 2021–2026 Weco Ecology Protection Organization (WEPO) · All Rights Reserved
            """.trimIndent(),
        ),
        LegalDoc(
            title = "Privacy Policy",
            body = """
                WEPO Privacy Policy
                Last updated: August 2026

                This policy explains how Weco Ecology Protection Organization (WEPO, "we") collects, uses, stores and protects the personal information you provide when using the WEPO Office app and the official website wepo2021.org (the "Services"). We process your information lawfully, fairly, minimally and in good faith.

                1. Information we collect
                01 Information you provide: name, department, title, employee number, phone number, email, avatar and other profile details when registering or when an administrator creates your account; text, images, files, location and form content you submit in chats, approvals, announcements, attendance, cloud drive and schedules; name, email, subject and message submitted via Contact or Join Us forms.
                02 Automatically collected technical information: device name, model, operating system, app version, access time, referring page and time spent, and necessary runtime logs.
                03 Anonymous statistics collected via cookies and similar technologies (website only) to understand overall visits and improve the Services.
                04 To deliver messages in real time and keep accounts secure, we record signed-in device lists, session identifiers and necessary connection status.
                05 We do not collect personal information unrelated to the Services and do not proactively collect sensitive information such as biometrics or family financial details.

                2. How we use information
                01 For identity, permission checks, message sync and offline delivery, notifications, attendance records and organization collaboration.
                02 To respond to your inquiries, partnership discussions and volunteer applications and to contact you about possible project collaboration.
                03 To improve content, features and accessibility, and to optimize the Services using anonymous statistics.
                04 For troubleshooting, security auditing and risk prevention; and to cooperate with required procedures when laws demand or when necessary to protect WEPO and users.
                05 We do not use your personal information for advertising or commercial marketing, and we do not sell it.

                3. Sharing and disclosure
                01 WEPO is a non-profit organization and does not sell, rent or trade your personal information.
                02 We do not disclose your information to third parties except: with your explicit consent; as required by law or competent authorities; or as necessary to protect the lawful rights of WEPO and users.
                03 To provide technical services (such as server hosting, email delivery and update distribution), we may entrust third parties to process necessary data under equivalent confidentiality and security obligations.
                04 Information you submit within WEPO's organization structure is shown to authorized administrators to the extent needed for organization management.

                4. Cookies and similar technologies
                01 We use necessary cookies to support basic website functions and analytics cookies to understand anonymous visits.
                02 You can refuse or delete cookies in your browser settings; core content remains accessible, though some features may be limited.
                03 On first visit we ask for consent via a popup and record your choice locally; you can clear browser data to choose again.
                04 Live chat uses a session-level random identifier stored only in the current tab (invalid when closed). We do not fingerprint devices or track across sessions.

                5. Device permissions
                01 Location: read only when you use attendance check-in or field check-in features; field check-in requires real coordinates. Declining makes these features unavailable but does not affect browsing or other features.
                02 Camera and photos: used only when you take a photo, scan a code, change your avatar, send images or upload files.
                03 Microphone: used only when you record voice or start or answer voice/video calls.
                04 Notifications: used to push new messages, approvals, announcements, update alerts and account status notices; you can turn them off in system settings at any time.
                05 You can manage permissions in system settings; withdrawing consent does not affect processing already carried out based on it.

                6. Storage and security
                01 Your information is stored in structured text on WEPO servers, protected by access control, encrypted transport (HTTPS/WSS) and end-to-end encryption where enabled.
                02 Credentials are stored in the platform's encrypted storage. Logs and error messages never include credentials, full phone numbers or passwords.
                03 We retain your information only as long as necessary for the purposes described and then delete or anonymize it, unless law requires otherwise.
                04 Although we take reasonable security measures, no internet transmission is absolutely secure. Please protect your account, password and key backup.

                7. Your rights
                01 You may access and copy your personal information; in Me — Edit profile you can view and correct your name, avatar and email.
                02 You may correct inaccurate information, request deletion of your information or withdraw consent; withdrawal does not affect prior processing based on consent.
                03 You can view and sign out other devices, change your password, sign out and clear local credentials in the app.
                04 You may submit requests via the contact details below or the website's Contact page; we will respond within a reasonable period after verifying your identity.
                05 If you have concerns about processing, you may also contact your organization's IT department or relevant regulators.

                8. Children's information
                01 We highly value children's privacy. Processing of information of children under 14 follows WEPO's Children's Privacy Statement.
                02 We do not proactively collect children's information beyond what the Services require, nor use it for commercial marketing.
                03 If we discover that children's information was collected without guardian consent, we will delete it as soon as possible.

                9. Policy updates
                01 This policy may be updated due to legal changes or service adjustments; the updated version will be published in the Services with its update date.
                02 If an update materially changes your rights, we will notify you prominently on the website or in the app.
                03 For questions about this policy, contact contact@wepo2021.org.

                10. Contact us
                WEPO Headquarters: No. 33 Shengxing Avenue, Liangjiang New Area, Chongqing, China
                Email: contact@wepo2021.org
                Phone: +86 023-8616-1804
                International affairs: international@wepo2021.org
                Website: https://wepo2021.org
                © 2021–2026 Weco Ecology Protection Organization (WEPO) · All Rights Reserved
            """.trimIndent(),
        ),
        LegalDoc(
            title = "Children's Privacy",
            body = """
                WEPO Children's Privacy Statement
                Last updated: August 2026

                This statement explains how Weco Ecology Protection Organization (WEPO, "we") processes the personal information of children under 14 ("children"). It supplements WEPO's Privacy Policy. WEPO mainly serves young people with ecology education and volunteer programs, does not target commercial services at children, and does not profile or push targeted content to children.

                1. Scope
                01 This statement applies to all scenarios involving children's personal information on our website, online event registration, offline projects and the WEPO Office app.
                02 WEPO mainly provides ecology education and volunteer practice for young people and does not offer office or commercial services directly to children under 14.
                03 If this statement conflicts with the Privacy Policy, this statement prevails for children's personal information.

                2. Children's information we collect
                01 We collect only children's information necessary for education, event registration, safety and organization management, such as name, age, gender, guardian contact and school or organization.
                02 We do not proactively collect sensitive information such as biometrics, precise location or family financial details; app features such as attendance location are used only with guardian consent and when necessary for organization management.
                03 If we need information beyond this scope, we will obtain separate guardian consent in advance.

                3. Guardian consent
                01 Children participating in WEPO's online or offline activities or using the Services require a parent or other guardian to register, read this statement and give explicit consent.
                02 Guardians should ensure the information submitted is accurate and may withdraw consent at any time.
                03 If we discover that children's information was collected without guardian consent, we will delete it as soon as possible and stop processing.

                4. Use and sharing
                01 Children's information is used only for event organization, safety, necessary contact, organization collaboration and project review records, never for commercial marketing.
                02 We do not disclose children's information to third parties except as required by law or necessary to protect a child's personal safety.
                03 Before using children's images for activities or publicity, we will explain the purpose and obtain explicit guardian consent.
                04 We do not use children's information for automated decision-making or targeted pushes.

                5. Guardians' rights
                01 Guardians may access, copy and correct their child's personal information held by WEPO.
                02 Guardians may request deletion of the child's personal information or withdraw consent.
                03 Guardians may submit requests to contact@wepo2021.org; we will handle them within a reasonable period after verifying identity.
                04 Guardians may also contact their organization's IT department for access, correction and deletion requests related to accounts.

                6. Contact us
                01 For questions, comments or complaints about this statement, contact us via the website's Contact page or the details below.
                02 Email: contact@wepo2021.org
                03 Phone: +86 023-8616-1804
                04 Headquarters: No. 33 Shengxing Avenue, Liangjiang New Area, Chongqing, China
                05 We will respond within a reasonable period after receiving requests and continually improve child privacy protections.
                © 2021–2026 Weco Ecology Protection Organization (WEPO) · All Rights Reserved
            """.trimIndent(),
        ),
    )
}
