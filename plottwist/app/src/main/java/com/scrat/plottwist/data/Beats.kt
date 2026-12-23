package com.scrat.plottwist.data

/**
 * The offline story bank. Each block is a scene in shot-list form:
 *   A / B   narrator over location A / B      hn ln vn t c  narrator over hero / love / villain / both / the clue
 *   h l v   that character speaks
 * A mood mark may follow the code: ! hit, ~ soft, - calm, _ sad.
 * (t+) (t-) (h+) (p+) (d+) keep a line only when trust, heat, power or danger leans that way.
 */
internal object Beats {

    /** How the last episode's move plays out. Several takes per intent. */
    val reactions: Map<Intent, List<String>> = mapOf(
        Intent.CONFRONT to listOf(
            """
            hn! {H} does not lower {Hp} voice. The whole room hears it.
            x _ You want an answer? You will not like it.
            h! Then make me hate it. Just stop lying.
            x I kept quiet because the truth has your name on it.
            """,
            """
            h! Look at me when I am talking to you.
            x! You have no idea what you just walked into.
            h Then explain it. Slowly. I have all night.
            hn A muscle jumps in that perfect face. {H} finally has an opening.
            """,
        ),
        Intent.LIE to listOf(
            """
            h- Everything is fine. I do not know anything about it.
            hn {H} smiles while saying it. Somewhere inside, something locks.
            x You are a very good liar. I should know.
            hn~ The lie holds. For now.
            """,
            """
            hn {H} tells the lie so smoothly that it almost sounds like a memory.
            x Funny. That is not what I heard an hour ago.
            h Then whoever told you that is playing us both.
            """,
        ),
        Intent.RUN to listOf(
            """
            hn! {H} runs. No bag, no plan, no looking back.
            B {B}. The first place nobody would think to look.
            l You really thought I would not follow you?
            h_ I hoped you would. That is the problem.
            """,
            """
            B! By the time anyone notices, {H} is already at {B}.
            hn {Hp} phone buzzes. One message. No name.
            v Run as far as you like. I own the road.
            """,
        ),
        Intent.ROMANCE to listOf(
            """
            t~ For one breath there is no plan, no enemy, no clock. Only this.
            l~ If you do that again, I will forget which side I am on.
            h~ Then forget.
            vn! Across the room, {V} watches, and quietly raises a phone.
            """,
            """
            t~ {H} moves closer. {L} does not move away.
            l~ This is a terrible idea.
            h~ Name one good one we have had.
            t! The door opens. Of course the door opens.
            """,
        ),
        Intent.FORGIVE to listOf(
            """
            h~ I am not going to carry this any more. I forgive you.
            x_ Do not say that. You do not know all of it yet.
            hn~ {H} says it anyway. It is the bravest thing in the room.
            """,
            """
            hn~ {H} puts the anger down like something heavy.
            x I had a whole speech ready. For a fight.
            h~ Save it. Tell me what really happened.
            """,
        ),
        Intent.REVENGE to listOf(
            """
            hn! {H} stops crying. It is so much worse than the crying.
            h I will take it all. The name, the money, the smile.
            v Is that a threat, sweetheart?
            h! It is a schedule.
            """,
            """
            hn By midnight {H} has made three calls. By dawn, three doors have closed on {V}.
            v! Who did this? Who?
            h- I sent flowers. Did you not get the card?
            """,
        ),
        Intent.INVESTIGATE to listOf(
            """
            B {B}. No lights. {H} counts the steps and holds {Hp} breath.
            c Then the torch beam finds it: {clue}.
            h Why would anyone keep this?
            c! Because somebody was meant to find it. And somebody else was meant to stop them.
            """,
            """
            hn {H} goes looking, and the looking gets loud.
            c Under the dust, exactly where it should not be: {clue}.
            l Put that back. Please. You do not know who is watching.
            """,
        ),
        Intent.CONFESS to listOf(
            """
            h_ I have to tell you something, and after I do you may never look at me the same way.
            t The words come out in the wrong order. They come out anyway.
            x_ How long were you going to let me believe it?
            h_ Until I was brave. So, tonight.
            """,
            """
            h! I am done hiding. Ask me anything. I will answer.
            x Anything? Then start with the night this began.
            hn~ And {H} does. Every word.
            """,
        ),
        Intent.BARGAIN to listOf(
            """
            h- You want something. I want something. Sit down.
            x You have nothing I need.
            h Then why are you still listening?
            hn A long silence. Then a hand slides a pen across the table.
            """,
            """
            hn {H} names a price. Nobody in the room breathes.
            x! That is outrageous.
            h- That was the friendly number. Tomorrow there is another one.
            """,
        ),
        Intent.TRUST to listOf(
            """
            h~ All right. I am with you. Do not make me regret it.
            x~ You have no idea what that costs me to hear.
            t~ Two people, one plan, and not a single guarantee.
            """,
            """
            hn~ Against every instinct, {H} says yes.
            x Then there is something you need to know before sunrise.
            vn {V} already knows. That is the trouble with walls.
            """,
        ),
        Intent.REFUSE to listOf(
            """
            h! No.
            x I do not think you understood the question.
            h I understood it perfectly. The answer is still no.
            vn! Nobody has said that word to {V} in years. It shows.
            """,
            """
            hn! {H} tears it in half. Then in half again.
            x Do you know what you just threw away?
            h- The last thing you could hold over me.
            """,
        ),
        Intent.FIGHT to listOf(
            """
            hn! It happens fast. Glass. A shout. {H} is still standing.
            v! You will pay for that.
            h! Put it on my bill.
            l Move! There are more of them coming!
            """,
            """
            t! {H} swings first and thinks later.
            x! Are you out of your mind?
            h Yes. Ask me again when my hand stops hurting.
            """,
        ),
        Intent.PROTECT to listOf(
            """
            hn! {H} steps in front. There is no time to be afraid.
            x Why would you do that? For me?
            h~ Ask me later. Can you walk?
            v How touching. Now I know exactly where to press.
            """,
            """
            t! {H} gets there one second before it is too late.
            l_ You should have saved yourself.
            h~ I did.
            """,
        ),
        Intent.EXPOSE to listOf(
            """
            hn! {H} takes the microphone. A hundred phones go up.
            h! Everyone here deserves to know what {V} has been doing.
            v! Turn that off. Turn it off now!
            hn By the time the screens go dark, the whole city has seen it.
            """,
            """
            h Smile. You are live.
            v! You little fool. Do you know who is watching this?
            h- Everyone. That was the point.
            """,
        ),
        Intent.WAIT to listOf(
            """
            hn- {H} says nothing. Silence, it turns out, is a very sharp knife.
            v Nothing to say? I was hoping for tears.
            hn And because nobody is guarding their words any more, {V} makes a mistake.
            v Not that it matters. By Friday it will all be done.
            h Friday. Thank you.
            """,
            """
            hn- {H} waits, and watches the reflection in the window instead of the faces.
            l You saw it too. Do not turn around.
            """,
        ),
        Intent.JOKE to listOf(
            """
            hn~ It is absolutely the wrong moment. {H} does it anyway.
            l~ Did you really just do that? Here? Now?
            h~ You smiled. I saw it. That is evidence.
            vn {V} does not smile. {V} makes a note.
            """,
            """
            h~ In my defence, nobody told me this was a serious kidnapping.
            x I have never met anyone like you.
            hn~ For three whole seconds, everyone forgets to be dangerous.
            """,
        ),
        Intent.OTHER to listOf(
            """
            hn! Nobody saw it coming. That is exactly why it works.
            l You are full of surprises. I have not decided whether I like it.
            v Interesting. I had plans for every move but that one.
            """,
            """
            hn {H} does the one thing nobody in the room had prepared for.
            v! Somebody stop {Ho}!
            l~ Too late. That is what I like about {Ho}.
            """,
        ),
    )

    /** Season spine: ten stages, several takes each. */
    val stages: List<List<String>> = listOf(
        // 1 hook
        listOf(
            """
            # The First Lie
            A! {logline}
            A {A}. One hour before everything goes wrong.
            v You do not belong here. We both know it.
            hn {H} has been told that before. Never by someone so afraid.
            l Leave {Ho} alone.
            hn {H} turns. {L}. Of all people.
            l~ We need to talk. Not here. They are listening.
            c! And in {Hp} pocket, something that was not there a minute ago: {clue}.
            Q {L} is waiting for an answer. What does {H} do?
            > Follow {L} and hear {Lo} out
            > Confront {V} in front of everyone
            > Slip away and examine {theclue}
            """,
            """
            # Strangers With History
            A! {logline}
            l Do not turn around. Just keep walking.
            h And why would I do that?
            l Because {V} has been watching you for eleven minutes.
            vn Across the room, {V} lifts a glass. Smiling.
            v Finally. I was starting to think you had lost your nerve.
            A {A} has never felt so small.
            c! Then {H} sees it. {clue}. It should not exist.
            Q Two people, two stories. Who does {H} believe?
            > Trust {L} and leave together
            > Walk up to {V} and demand the truth
            > Lie to both of them
            """,
            """
            # Before the Fall
            hn! {logline}
            A Tonight, {A} is full of people pretending.
            v~ There you are. I have been telling everyone about you.
            h Only the good parts, I hope.
            v There were good parts?
            l That is enough, {V}.
            hn Nobody speaks to {V} like that. Nobody but {L}.
            c! Someone presses it into {Hp} hand in the crowd: {clue}. No note. No name.
            Q Every eye is on {H}. What now?
            > Make a joke and break the tension
            > Ask {L} why {Lt} just risked everything
            > Search the crowd for whoever did it
            """,
        ),
        // 2 bargain
        listOf(
            """
            # The Offer
            l I can get you out of this. But you will have to pretend to be mine.
            h Pretend what, exactly?
            l~ That you can stand me.
            vn {V} already has a guest list, a photographer and a trap.
            v I do love a new couple. They break so easily.
            B Later, at {B}, the plan sounds almost sensible.
            l One rule. Do not fall for it.
            h~ Speak for yourself.
            t! Behind them, a camera clicks.
            Q Somebody has a photograph. How does {H} play it?
            > Kiss {L} so that it looks real
            > Chase whoever took the photograph
            > Refuse the deal and go it alone
            """,
            """
            # An Enemy at Dinner
            A Dinner at {A}. Four courses. Three enemies.
            v So tell us, {H}. Where exactly do you come from?
            h Somewhere people say thank you.
            l (t+) ~ I like {Ho}.
            l (t-) Careful, {H}. That was almost brave.
            v Then you will not mind a small toast. To honesty.
            hn The glass smells wrong. Only {H} notices.
            v! Go on. Drink.
            Q The whole table is watching the glass.
            > Swap the glasses while nobody is looking
            > Refuse to drink and say why
            > Pretend to drink and watch {V}
            """,
            """
            # Terms and Conditions
            v I will make this simple. Name your price and disappear.
            h You could not afford my bus fare.
            v! I could buy the bus. And the driver.
            hn The number on the cheque has more zeroes than {Hp} whole life.
            l Do not touch it. It is not a gift, it is a leash.
            h And what are you offering?
            l~ Nothing. Just me. And I am not much of a bargain.
            Q One cheque. One hand held out.
            > Tear up the cheque
            > Take {Lp} hand
            > Take the money and use it against {V}
            """,
        ),
        // 3 first clue
        listOf(
            """
            # What Was Hidden
            B {B}. Nobody has been here in months. Somebody has been here tonight.
            c There it is again. {theclue}.
            h This was never lost. It was hidden.
            l_ I was hoping you would not find that.
            h! You knew?
            l I knew there was a secret. I did not know that it was yours.
            vn Outside, headlights sweep across the wall. {V}.
            v Check every room.
            Q Thirty seconds until the door opens.
            > Hide with {L} in the dark
            > Destroy {theclue} before {V} sees it
            > Walk out and face {V}
            """,
            """
            # The Wrong File
            hn Three in the morning. {H} has read the same page nine times.
            c {theclue}. The date is wrong. The date is impossible.
            h If this is real, everything they told me is a lie.
            v Oh, not everything. Your coat really is terrible.
            hn! {V}. In the doorway. Alone.
            v Ask me what you want to ask me. Go on. I am in a generous mood.
            l {H}, do not. It is what {Vt} wants.
            Q {V} is offering answers. Nothing is free.
            > Ask {V} what really happened
            > Leave with {L} and keep the evidence
            > Bluff that there are copies everywhere
            """,
        ),
        // 4 villain moves
        listOf(
            """
            # The Trap Closes
            v! I warned you. I was even polite about it.
            A By noon {Hp} name is on every screen at {A}.
            h_ None of this is true.
            v Truth is whatever is still standing at the end of the day.
            hn The plan is finally clear. {V} means to {scheme}.
            l (t+) Then we stop {Vo}. Tonight. Together.
            l (t-) I told you to stay out of it. Why do you never listen?
            hn! A door locks behind {H}. From the outside.
            Q Trapped, with a clock running.
            > Break the lock and fight the way out
            > Call {L} and admit everything
            > Offer {V} a deal through the door
            """,
            """
            # Everybody Has a Price
            vn {V} collects people the way others collect watches.
            v Your friend was cheap. I expected at least a negotiation.
            h! Who? Who did you buy?
            v Does it matter? The point is to {myscheme}. You are just in the way.
            l I swear to you, it was not me.
            hn {L} is pale. {L} is also holding a second phone.
            h Then why are you shaking?
            Q {L} is hiding something. What does {H} do?
            > Grab the phone and read it
            > Trust {L} without asking
            > Walk away from both of them
            """,
        ),
        // 5 closeness
        listOf(
            """
            # One Quiet Night
            B~ {B}. For the first time in days, nobody is chasing them.
            l~ You talk in your sleep, you know.
            h~ What did I say?
            l~ My name. Twice. The second time you sounded annoyed.
            t~ Laughing hurts. They do it anyway.
            l_ There is something I have not told you. If I do, this ends.
            h~ Then give me five more minutes.
            hn! {Lp} phone lights up on the floor between them. It is {V}. And it says: well done.
            Q {H} has seen the message. {L} has not noticed.
            > Kiss {L} and say nothing
            > Ask {L} about the message
            > Take the phone and slip away
            """,
            """
            # Almost
            t~ Rain on the roof. One blanket. A great deal of pretending.
            h~ What happens when this is over?
            l~ I go back to being someone you would not like.
            h~ I barely like you now.
            l~ You are a dreadful liar.
            (h+) t~ Nobody remembers who moved first. Everybody will remember what came next.
            (t-) l_ I do not deserve that look. You will see why soon.
            B! Glass breaks downstairs at {B}. They are not alone.
            Q Somebody is in the building.
            > Protect {L} and block the door
            > Go down and fight whoever it is
            > Run through the back together
            """,
        ),
        // 6 secret
        listOf(
            """
            # The Secret
            v Shall I tell them, or will you?
            h! Do not.
            v Too late. Gather round, everybody.
            hn! And there it is, out loud, in front of everyone: {secret}.
            l_ Tell me that is not true.
            h_ I was going to tell you.
            l_ When? Before or after I fell for it?
            A Nobody at {A} says a word.
            Q {L} is walking to the door.
            > Run after {L} and confess everything
            > Turn on {V} and expose {Vp} plan
            > Let {L} go and stay silent
            """,
            """
            # Out Loud
            c It was all there from the start, in {theclue}.
            l I worked it out. I wish I had not.
            h_ Then say it. One of us should.
            l! {secret}.
            hn The words change the temperature of the room.
            v So the lovebirds finally read the last page. How sweet. How late.
            h You were counting on us breaking.
            v! I was counting on you breaking first.
            Q The secret is out. {V} is smiling.
            > Forgive {L} and stand together
            > Use the secret as a weapon against {V}
            > Make a deal with {V} to protect {L}
            """,
        ),
        // 7 low point
        listOf(
            """
            # Rock Bottom
            hn_ No allies. No money. No sleep. {H} is out of road.
            v Look at you. I almost feel something.
            h_ You have won. Is that what you came to hear?
            v I came to watch. In the morning I will {myscheme}, and nobody will be left to object.
            l (t+) ~ Somebody will.
            hn (t+) ! {L}. Soaked, breathless, and back.
            hn (t-) _ {H} looks for {L} in the crowd. The place where {Lt} stood is empty.
            c But there is one thing that {V} forgot to take. {theclue}.
            Q One last thing left to use. How?
            > Take {theclue} to the press
            > Set a trap for {V} with it
            > Trade it for {Lp} safety
            """,
            """
            # The Betrayal
            l_ Sign it. Please. If you sign, {Vt} lets you live.
            h! You are working for {Vo}.
            l_ I was. Before you. It is not an excuse.
            v! It never is. The pen, {H}.
            hn The paper would give {V} everything needed to {scheme}.
            (h+) hn~ Under the table, where {V} cannot see, {L} takes {Hp} hand. And squeezes twice.
            (t-) hn_ {H} looks at {L} and sees a stranger wearing a familiar face.
            v I am waiting.
            Q The pen is in {Hp} hand.
            > Sign it with a false name
            > Stab the pen into the table and refuse
            > Trust the look in {Lp} eyes
            """,
        ),
        // 8 regroup
        listOf(
            """
            # The Plan
            B {B}. A map, cold coffee and the worst idea anyone has ever had.
            h They think I am finished. So let us use that.
            l You want to walk straight back in there?
            h- Through the front door. In something expensive.
            l~ I have never been so frightened or so interested.
            vn Meanwhile {V} opens a drawer and finds it empty.
            v! Where is it? Where is {theclue}?
            c In {Hp} hands. For the first time, {H} is ahead.
            Q The night of the plan. What is the first move?
            > Disguise and sneak in through the staff door
            > Expose {V} live in front of everyone
            > Offer {V} a final deal, wearing a wire
            """,
            """
            # An Unexpected Ally
            hn The knock comes at four in the morning.
            v Do not shoot. I came alone.
            h! Give me one reason.
            v Because somebody bigger than me wants us both gone. And I am not ready to be gone.
            l It is a trick. It is always a trick.
            v Then be clever and use me.
            (p+) h- You will do exactly what I say. Starting with the truth.
            (d+) hn! Outside, three cars stop. Nobody gets out.
            Q Can an enemy be useful?
            > Work together with {V} for one night
            > Lock {V} in and search {Vp} car
            > Refuse and escape with {L}
            """,
        ),
        // 9 twist
        listOf(
            """
            # Plot Twist
            A {A}. Everyone is here. Everyone is in the wrong place.
            v You really never guessed? I left it right in front of you.
            c {theclue}. {H} looks again. Properly, this time.
            h! No. That is not possible.
            c! {twist}.
            l_ I wanted to tell you every single day.
            hn Every kindness, every lie, every locked door. It all turns over and shows its other face.
            v So. Now that you know, who are you going to be?
            Q Everything {H} believed was wrong. One night left.
            > Forgive the lie and finish this together
            > Take revenge on everyone who knew
            > Walk away from all of it
            """,
            """
            # The Other Side of the Story
            B {B}, in the dark. A recording starts to play.
            hn The voice on it is one that {H} knows better than {Hp} own.
            c! And it says it plainly. {twist}.
            h! How long have you known?
            l_ Long enough to hate myself for it.
            v! Touching. But the police are nine minutes away, and one of us is going with them.
            hn {V} still means to {scheme}. There is just enough time to stop it.
            Q Nine minutes. One choice.
            > Tell the police everything, publicly
            > Protect {L} and take the blame
            > Fight {V} for the evidence
            """,
        ),
    )

    /** Finales, chosen by how the viewer has been playing. */
    val finales: Map<String, List<String>> = mapOf(
        "Love Ending" to listOf(
            """
            # And Then, Us
            A! {A}. The last stand. {V} raises a hand, and nobody moves to obey.
            v! Do something! All of you!
            h- They are. They are leaving.
            vn {V} had everything ready to {scheme}. All of it needed people to be afraid.
            l~ So. It is over. You are free of me, if you want to be.
            h~ I have been free for a while. I kept turning up anyway.
            t~ This time nobody is watching. This time nobody is pretending.
            l~ Ask me again how it ends.
            h~ It does not.
            """,
        ),
        "Power Ending" to listOf(
            """
            # The Head of the Table
            A! {A}. The chair at the head of the table is empty for exactly four seconds.
            hn! Then {H} sits down in it.
            v You would not dare.
            h- Your accounts, your allies, your locks. I changed all of them on Tuesday.
            v_ What happens to me?
            h You work for me now. Try to be on time.
            l (t+) ~ Remind me never to play cards with you.
            l (t-) _ I hope that chair is warm, {H}. It looks lonely.
            hn- {H} looks out at everything that was once out of reach. And starts making changes.
            """,
        ),
        "Justice Ending" to listOf(
            """
            # The Whole Truth
            hn! No more whispers. {H} lays it on the table in front of the whole world: {theclue}.
            v That proves nothing.
            h! It proves that you meant to {scheme}. The rest you just said out loud, into a microphone.
            vn! The colour leaves {Vp} face. The doors open.
            v_ You could have been like me.
            h- That was the only thing I was ever afraid of.
            l~ How does it feel?
            h~ Quiet. I had forgotten what that sounds like.
            A~ Morning comes to {A}, as if it had been waiting outside all along.
            """,
        ),
        "Tragic Ending" to listOf(
            """
            # What It Cost
            A! {A}, after the shouting. One light still swings.
            v_ I only ever wanted to be the one who was not left behind.
            hn_ {V} is finished. It should feel better than this.
            l_ Hey. Look at me, not at that. Did we win?
            h_ We won. Stay awake. We won.
            l~ Then say my name like you did that night.
            t_ {H} says it. Once. Twice. The second time, it does not sound annoyed at all.
            hn_ Some doors you walk through together. Some you hold open.
            B- One year later, somebody leaves a single flower at {B}. And smiles.
            """,
        ),
        "Freedom Ending" to listOf(
            """
            # Nobody's Ending But Mine
            v Name it. The money, the house, the name. What do you want?
            h- None of it.
            v! Everybody wants something.
            h I did. I wanted you to have to ask.
            hn! {H} puts {theclue} on the table, and walks out of {A} by the front door.
            l_ Will I see you again?
            h~ Maybe. When I am somebody I chose.
            hn- The road is long and empty and entirely {Hp} own.
            B~ For the first time in the whole story, nobody knows what {H} will do next.
            """,
        ),
        "Shadow Ending" to listOf(
            """
            # The New Villain
            hn! It turns out that beating {V} is easy. You only have to stop being kind.
            v_ I taught you too well.
            h- You taught me nothing. You just stood in the light.
            hn {H} knows the plan to {scheme}. {H} thinks that it was too small.
            l_ This is not who you are.
            h Look closer.
            A! In {A}, the lights go down, and everyone turns to the same chair.
            c {theclue} goes into a locked drawer. For next time.
            """,
        ),
    )
}
