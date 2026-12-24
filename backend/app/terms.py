"""Terms of use: /terms (Russian), /terms?lang=en, /terms?lang=tg; static copy in docs/terms.

Rendered by privacy.render. {contact}, {contact_block} and {privacy} are filled in there.
Keep it true to what the app does (plans, trial, ads, refunds through support / Telegram Stars).
"""

UPDATED = {"ru": "24 декабря 2026 г.", "en": "December 24, 2026", "tg": "24 декабри 2026"}

TEXT = {
"ru": dict(
    title="Условия использования Sipar VPN",
    updated="Последнее обновление",
    sections=[
        ("", "1. Общие положения", """
<p>Эти условия регулируют использование приложения Sipar VPN и его серверов (далее — «Сервис»).
Устанавливая и используя приложение, вы соглашаетесь с этими условиями и с
<a href="{privacy}">Политикой конфиденциальности</a>. Если вы не согласны — не используйте Сервис.</p>"""),
        ("service", "2. Что такое Сервис", """
<p>Sipar VPN создаёт зашифрованное соединение между вашим устройством и нашими серверами.</p>
<ul>
<li><b>Бесплатная версия:</b> показывается реклама, один сеанс длится до 1 часа, после чего нужно подключиться
снова; дополнительное время можно получить за просмотр рекламы.</li>
<li><b>Премиум:</b> без рекламы и без ограничения сеанса, а также дополнительные функции, перечисленные
на экране «Премиум» в приложении.</li>
</ul>
<p>Состав функций, список серверов и ограничения бесплатной версии могут меняться.</p>"""),
        ("account", "3. Аккаунт", """
<ul>
<li>Аккаунт создаётся автоматически при первом запуске, без регистрации.</li>
<li>Бесплатный пробный период предоставляется один раз на одно устройство.</li>
<li>Чтобы сохранить Премиум при смене телефона, войдите через Google или обратитесь в поддержку,
указав ваш ID из приложения.</li>
<li>Не передавайте доступ к своему аккаунту другим людям.</li>
</ul>"""),
        ("premium", "4. Премиум и оплата", """
<ul>
<li>Премиум покупается на выбранный срок (например, 1, 3 или 12 месяцев). Актуальные цены показаны
в приложении перед оплатой.</li>
<li>Оплата производится способами, указанными в приложении (например, Telegram Stars), или с помощью кода
активации. <b>Автоматического продления нет</b> — по окончании срока Премиум просто отключается,
и вы можете продлить его сами.</li>
<li>Премиум начинает действовать сразу после подтверждения оплаты. Если вы продлеваете действующий
Премиум, новый срок добавляется к оставшемуся.</li>
<li>Дни Премиума, полученные за приглашения и в подарок, денежной стоимости не имеют.</li>
</ul>"""),
        ("refund", "5. Возврат средств", """
<p>Если после оплаты Премиум не включился или Сервис не работает по нашей вине, напишите нам {contact}
в течение 14 дней после оплаты, указав ваш ID из приложения. Мы включим Премиум или вернём оплату
(для Telegram Stars — возвратом звёзд через Telegram). В остальных случаях оплата за уже начавшийся срок
не возвращается, если иное не предусмотрено законом.</p>"""),
        ("rules", "6. Что запрещено", """
<p>Используя Сервис, запрещается:</p>
<ul>
<li>нарушать закон, в том числе распространять вредоносные программы, материалы с насилием над детьми,
мошеннические материалы;</li>
<li>рассылать спам, проводить атаки на другие сети и устройства (DDoS, взлом, сканирование портов);</li>
<li>пытаться взломать Сервис, обойти ограничения бесплатной версии или пробного периода;</li>
<li>перепродавать или массово раздавать доступ к Сервису и ключи подключения.</li>
</ul>
<p>При нарушении мы можем ограничить или заблокировать аккаунт без возврата средств.</p>"""),
        ("law", "7. Законы вашей страны", """
<p>Вы самостоятельно отвечаете за то, чтобы использование VPN соответствовало законам страны, в которой
вы находитесь.</p>"""),
        ("liability", "8. Ограничение ответственности", """
<p>Сервис предоставляется «как есть». Мы стараемся, чтобы он работал быстро и без перерывов, но не можем
гарантировать постоянную доступность, определённую скорость или работу конкретных сайтов и приложений:
это зависит в том числе от вашего оператора связи и сетевых ограничений. В пределах, разрешённых законом,
мы не несём ответственности за косвенные убытки, связанные с использованием Сервиса.</p>"""),
        ("changes", "9. Изменения условий", """
<p>Мы можем обновлять эти условия. Новая версия публикуется на этой странице с датой обновления;
о важных изменениях мы сообщим в приложении. Продолжая пользоваться Сервисом, вы принимаете новую версию.</p>"""),
        ("contact", "10. Контакты", "<p>{contact_block}</p>"),
    ],
    contact_link="в Telegram",
    contact_none="через кнопку «Поддержка» в настройках приложения",
),
"en": dict(
    title="Sipar VPN Terms of Use",
    updated="Last updated",
    sections=[
        ("", "1. General", """
<p>These terms govern the use of the Sipar VPN app and its servers (the "Service"). By installing and using the
app you agree to these terms and to the <a href="{privacy}">Privacy Policy</a>. If you do not agree, do not use
the Service.</p>"""),
        ("service", "2. The Service", """
<p>Sipar VPN creates an encrypted connection between your device and our servers.</p>
<ul>
<li><b>Free version:</b> shows ads; one session lasts up to 1 hour, then you connect again; extra time can be
earned by watching an ad.</li>
<li><b>Premium:</b> no ads, no session limit, plus the extra features listed on the "Premium" screen of the app.</li>
</ul>
<p>Features, the server list and the free version's limits may change.</p>"""),
        ("account", "3. Account", """
<ul>
<li>An account is created automatically on first launch, with no sign-up.</li>
<li>The free trial is given once per device.</li>
<li>To keep Premium when you change phones, sign in with Google or contact support with your ID from the app.</li>
<li>Do not share access to your account with other people.</li>
</ul>"""),
        ("premium", "4. Premium and payment", """
<ul>
<li>Premium is bought for a chosen period (for example 1, 3 or 12 months). Current prices are shown in the app
before you pay.</li>
<li>Payment is made by the methods shown in the app (for example Telegram Stars) or with an activation code.
<b>There is no automatic renewal</b> — when the period ends Premium simply switches off and you can renew it
yourself.</li>
<li>Premium starts as soon as the payment is confirmed. When you renew active Premium, the new period is added
to the time left.</li>
<li>Premium days received for invitations or as a gift have no cash value.</li>
</ul>"""),
        ("refund", "5. Refunds", """
<p>If Premium did not turn on after payment, or the Service does not work through our fault, write to us {contact}
within 14 days of payment with your ID from the app. We will turn Premium on or refund the payment (for
Telegram Stars, by refunding the stars through Telegram). Otherwise payment for a period that has already
started is not refunded, unless the law says otherwise.</p>"""),
        ("rules", "6. What is not allowed", """
<p>When using the Service you must not:</p>
<ul>
<li>break the law, including spreading malware, child sexual abuse material or fraudulent content;</li>
<li>send spam or attack other networks and devices (DDoS, hacking, port scanning);</li>
<li>try to hack the Service or get around the limits of the free version or the trial;</li>
<li>resell or mass-distribute access to the Service or connection keys.</li>
</ul>
<p>If you break these rules we may limit or block the account without a refund.</p>"""),
        ("law", "7. Your local laws", """
<p>You are responsible for making sure that your use of a VPN complies with the laws of the country you are in.</p>"""),
        ("liability", "8. Limitation of liability", """
<p>The Service is provided "as is". We work to keep it fast and available, but we cannot guarantee constant
availability, a particular speed or that particular sites and apps will work: this also depends on your network
operator and network restrictions. To the extent permitted by law, we are not liable for indirect losses related
to the use of the Service.</p>"""),
        ("changes", "9. Changes", """
<p>We may update these terms. A new version is published on this page with its date; we will tell you about
important changes in the app. By continuing to use the Service you accept the new version.</p>"""),
        ("contact", "10. Contact", "<p>{contact_block}</p>"),
    ],
    contact_link="on Telegram",
    contact_none="with the Support button in the app's settings",
),
"tg": dict(
    title="Шартҳои истифодаи Sipar VPN",
    updated="Навсозии охирин",
    sections=[
        ("", "1. Муқаррароти умумӣ", """
<p>Ин шартҳо истифодаи барномаи Sipar VPN ва серверҳои онро («Хизмат») танзим мекунанд. Бо насб ва истифодаи
барнома шумо ба ин шартҳо ва ба <a href="{privacy}">Сиёсати махфият</a> розӣ мешавед. Агар розӣ набошед,
Хизматро истифода набаред.</p>"""),
        ("service", "2. Хизмат чист", """
<p>Sipar VPN байни дастгоҳи шумо ва серверҳои мо пайвасти рамзгузоришуда месозад.</p>
<ul>
<li><b>Версияи ройгон:</b> реклама нишон дода мешавад, як сеанс то 1 соат давом мекунад, баъд бояд аз нав
пайваст шавед; вақти иловагиро бо тамошои реклама гирифтан мумкин аст.</li>
<li><b>Премиум:</b> бе реклама ва бе маҳдудияти сеанс, инчунин имкониятҳои иловагие, ки дар экрани «Премиум»
нишон дода шудаанд.</li>
</ul>
<p>Имкониятҳо, рӯйхати серверҳо ва маҳдудиятҳои версияи ройгон метавонанд тағйир ёбанд.</p>"""),
        ("account", "3. Аккаунт", """
<ul>
<li>Аккаунт ҳангоми оғози аввал худкор, бе бақайдгирӣ сохта мешавад.</li>
<li>Давраи озмоишии ройгон ба як дастгоҳ як бор дода мешавад.</li>
<li>Барои нигоҳ доштани Премиум ҳангоми иваз кардани телефон бо Google ворид шавед ё бо ID-и худ аз барнома
ба дастгирӣ нависед.</li>
<li>Дастрасӣ ба аккаунти худро ба дигарон надиҳед.</li>
</ul>"""),
        ("premium", "4. Премиум ва пардохт", """
<ul>
<li>Премиум ба мӯҳлати интихобшуда (масалан 1, 3 ё 12 моҳ) харида мешавад. Нархҳои ҷорӣ пеш аз пардохт дар
барнома нишон дода мешаванд.</li>
<li>Пардохт бо роҳҳое, ки дар барнома нишон дода шудаанд (масалан Telegram Stars), ё бо коди фаъолсозӣ анҷом
дода мешавад. <b>Тамдиди худкор нест</b> — пас аз анҷоми мӯҳлат Премиум хомӯш мешавад ва шумо метавонед онро
худатон тамдид кунед.</li>
<li>Премиум баъд аз тасдиқи пардохт фавран фаъол мешавад. Ҳангоми тамдиди Премиуми амалкунанда мӯҳлати нав ба
вақти боқимонда илова мешавад.</li>
<li>Рӯзҳои Премиум, ки барои даъватҳо ё ҳамчун тӯҳфа гирифта шудаанд, арзиши пулӣ надоранд.</li>
</ul>"""),
        ("refund", "5. Баргардонидани пул", """
<p>Агар баъд аз пардохт Премиум фаъол нашуда бошад ё Хизмат бо айби мо кор накунад, дар давоми 14 рӯз пас аз
пардохт бо ID-и худ аз барнома ба мо {contact} нависед. Мо Премиумро фаъол мекунем ё пулро бармегардонем
(барои Telegram Stars — бо баргардонидани ситораҳо тавассути Telegram). Дар дигар ҳолатҳо пардохт барои
мӯҳлати оғозшуда баргардонида намешавад, агар қонун тартиби дигаре муқаррар накарда бошад.</p>"""),
        ("rules", "6. Чӣ манъ аст", """
<p>Ҳангоми истифодаи Хизмат манъ аст:</p>
<ul>
<li>вайрон кардани қонун, аз ҷумла паҳн кардани барномаҳои зараровар, маводи зӯроварӣ нисбат ба кӯдакон ва
маводи қаллобона;</li>
<li>фиристодани спам ва ҳамла ба шабакаҳо ва дастгоҳҳои дигар (DDoS, рахна, сканкунии портҳо);</li>
<li>кӯшиши рахна кардани Хизмат ё давр задани маҳдудиятҳои версияи ройгон ва давраи озмоишӣ;</li>
<li>аз нав фурӯхтан ё оммавӣ паҳн кардани дастрасӣ ба Хизмат ва калидҳои пайваст.</li>
</ul>
<p>Дар ҳолати вайронкунӣ мо метавонем аккаунтро бе баргардонидани пул маҳдуд ё баста кунем.</p>"""),
        ("law", "7. Қонунҳои кишвари шумо", """
<p>Шумо худатон масъул ҳастед, ки истифодаи VPN ба қонунҳои кишваре, ки дар он ҳастед, мувофиқ бошад.</p>"""),
        ("liability", "8. Маҳдудияти масъулият", """
<p>Хизмат «чунон ки ҳаст» пешниҳод мешавад. Мо кӯшиш мекунем, ки он тез ва бе қатъ кор кунад, аммо
дастрасии доимӣ, суръати муайян ё кори сайту барномаҳои мушаххасро кафолат дода наметавонем: ин аз ҷумла ба
оператори алоқаи шумо ва маҳдудиятҳои шабака вобаста аст. Дар доираи иҷозатдодаи қонун мо барои зарари
ғайримустақим аз истифодаи Хизмат масъул нестем.</p>"""),
        ("changes", "9. Тағйири шартҳо", """
<p>Мо метавонем ин шартҳоро навсозӣ кунем. Версияи нав бо санаи навсозӣ дар ҳамин саҳифа нашр мешавад; дар
бораи тағйироти муҳим дар барнома хабар медиҳем. Бо идомаи истифодаи Хизмат шумо версияи навро қабул мекунед.</p>"""),
        ("contact", "10. Тамос", "<p>{contact_block}</p>"),
    ],
    contact_link="дар Telegram",
    contact_none="тавассути тугмаи «Поддержка» дар танзимоти барнома",
),
}
