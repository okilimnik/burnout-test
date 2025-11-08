(ns loqui-health.llm
  (:require
   [clj-http.client :as http]
   [jsonista.core :as j]))

(def url "http://localhost:7860/")

(defn fetch [url input]
  (-> (http/post url {:body (j/write-value-as-string input)
                      :content-type :json
                      :accept :json
                      :verbose true})
      :body
      (j/read-value j/keyword-keys-object-mapper)))

(defn next-question [dimension question]
  (:next_question
   (fetch (str url "next-question") {:question_example question
                                     :bat_dimension (name dimension)})))

(defn score-answer [dimension question answer]
  (:score
   (fetch (str url "score-answer") {:asked_question question
                                    :bat_dimension (name dimension)
                                    :user_answer answer})))

