(ns loqui-health.bat
  (:refer-clojure :exclude [==])
  (:require
   [clojure.core.logic :refer :all]
   [clojure.core.logic.fd :as fd]
   [loqui-health.llm :as llm]))

;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;
;; 1. DATA DEFINITIONS
;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;

(def dimensions [:exhaustion :mental-distance :cognitive :emotional])
 
(def choices {"never" 0 "rarely" 1 "sometimes" 2 "often" 3 "always" 4})

(def questions
  {:exhaustion ["How often do you feel mentally or physically drained, even after rest?"
                "Do you feel that your energy runs out faster than before?"]
   :mental-distance ["Do you find it hard to care about your work or tasks?"
                     "Do you sometimes feel detached or cynical about what you do?"]
   :cognitive ["Have you noticed it’s harder to focus or remember things?"
               "Do you find it difficult to organize your thoughts or tasks?"]
   :emotional ["Do you feel more irritable or emotionally sensitive than usual?"
               "Do small things upset you more easily lately?"]})

(def followups
  {:exhaustion ["Can you tell me when you feel most drained during the day?"
                "Does rest or sleep help you recover?"]
   :mental-distance ["Have you noticed changes in how you relate to your work?"
                     "Do you feel indifferent or disconnected from colleagues?"]
   :cognitive ["Can you give an example of when you struggled to concentrate?"
               "Has this affected your daily tasks?"]
   :emotional ["Are you more easily upset or quick to anger than before?"
               "Have others noticed changes in your mood?"]})

;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;
;; 2. LOGIC RELATIONS
;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;

(defn valid-answero [value]
  (fd/in value (fd/interval 0 4)))

(defn sum-valueso [answers dim sum]
  (conde
   [(== answers '()) (== sum 0)]
   [(fresh [h t qdim val rest]
           (conso h t answers)
           (== h [qdim val])
           (sum-valueso t dim rest)
           (conde
            [(== qdim dim) (fd/in val (fd/interval 0 4)) (fd/+ rest val sum)]
            [(!= qdim dim) (== rest sum)]))]))

(defn needs-probeo [answers dim]
  (fresh [s]
         (sum-valueso answers dim s)
         (fd/in s (fd/interval 3 100))))

;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;
;; 3. STATE MACHINE STRUCTURE
;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;

(defn initial-state []
  {:stage :intro
   :answers {}
   :current-dim (first dimensions)
   :question-index 0
   :history []})

(defn next-question [state]
  (let [dim (:current-dim state)
        idx (:question-index state)
        qs (get questions dim)]
    (if (< idx (count qs))
      {:text (llm/next-question dim (nth qs idx))
       :type :likert
       :state (assoc state :stage :asking)}
      ;; all questions in this dim answered → go to next dim or eval
      (let [next-dim (second (drop-while #(not= % dim) dimensions))]
        (if next-dim
          (recur (assoc state :current-dim next-dim :question-index 0 :stage :asking))
          (assoc state :stage :evaluation))))))

(defn record-answer [state dim value]
  (let [answers (:answers state)
        updated (update answers dim (fnil conj []) value)]
    (assoc state :answers updated :question-index (inc (:question-index state)))))

(defn evaluate-burnout [answers]
  (run* [dim probe]
        (fresh [A]
               (== A (apply list (map (fn [[d vs]] [d (apply + vs)]) answers)))
               (conde
                [(needs-probeo (apply list (map (fn [[d v]] [d v]) answers)) :exhaustion)
                 (== dim :exhaustion)
                 (== probe (first (get followups :exhaustion)))]
                [(needs-probeo (apply list (map (fn [[d v]] [d v]) answers)) :mental-distance)
                 (== dim :mental-distance)
                 (== probe (first (get followups :mental-distance)))]
                [(needs-probeo (apply list (map (fn [[d v]] [d v]) answers)) :cognitive)
                 (== dim :cognitive)
                 (== probe (first (get followups :cognitive)))]
                [(needs-probeo (apply list (map (fn [[d v]] [d v]) answers)) :emotional)
                 (== dim :emotional)
                 (== probe (first (get followups :emotional)))]
                [(== dim :none)
                 (== probe "No strong burnout indicators found. Offer supportive summary.")]))))

(defn transition [state input]
  (case (:stage state)
    :intro
    (let [q (next-question (assoc state :stage :asking))]
      {:reply (:text q)
       :state (:state q)})
    
    :asking
    (if-let [input-value (get choices input)]
      (let [dim (:current-dim state)
            st2 (record-answer state dim input-value)
            nxt (next-question st2)]
        (if (= (:stage nxt) :evaluation)
          (let [result (evaluate-burnout (:answers st2))]
            {:reply (str "Thanks for sharing. " (second (first result)))
             :state (assoc st2 :stage :done)})
          {:reply (:text nxt)
           :state (:state nxt)}))
      {:reply "Please answer with a number between 0 (never) and 4 (always)."
       :state state})

    :done
    {:reply "We’ve reached the end of this short reflection. Remember, you’re not alone — if these feelings persist, consider reaching out for support."
     :state state}

    ;; fallback
    {:reply "I'm not sure what stage we're in."
     :state state}))

;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;
;; 4. DEMO INTERACTION LOOP (REPL simulation)
;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;

(def s (atom (initial-state)))

;; intro
(let [{:keys [reply state]} (transition @s nil)]
  (println "Agent:" reply)
  (reset! s (update state :history conj {:role "assistant" :text reply})))

;; simulate answering 2 exhaustion questions
(loop []
  (let [user (read-line)
        score (llm/score-answer (:current-dim @s) (-> @s :history last :text) user)
        {:keys [reply state]} (transition @s score)]
    (println "Agent:" reply)
    (reset! s (update state :history conj {:role "user" :text user :score score}))
    (when-not (= (:stage state) :done)
      (recur))))

;; final evaluation
;; -> "Thanks for sharing. Can you tell me when you feel most drained during the day?"
  