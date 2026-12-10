import { useEffect, useState } from "react";
import { get } from "./fetchers.ts";

/**
 * Custom React hook to fetch data from a given URL and manage the fetched data within state.
 * This hook supports JWT-based authentication, message handling, and conditional fetching.
 *
 * @param {any} initial - The initial value for the `data` state.
 * @param {string} url - The URL from which to fetch the data. If not provided, the fetch request will not be initiated.
 * @param {string|null} jwt - The JSON Web Token (JWT) for authorization. If provided, the token will be included in the request headers.
 * 
 * @returns {[any, function]} - Returns an array with two elements:
 *   - `data`: The state variable holding the fetched data.
 *   - `setData`: A function to manually update the `data` state.
 *
 * @example
 * const [data, setData] = useFetchState({}, 'https://api.example.com/data ', jwtToken, setMessage, setVisible);
 */
export default function useFetchState<T>(initial: T, url: string | null, jwt: string | null): [T, React.Dispatch<React.SetStateAction<T>>] {
    
    const [data, setData] = useState(initial);

    useEffect(() => {
        if (!url) return;

        let ignore = false;

        get(url, jwt)
            .then(r => r.json())
            .then(json => {
                if (!ignore) {
                    setData(json);
                }
            })
            .catch(console.error);

        // To avoid setting data if the parent component has already been dismounted. AbortController could be used, too.
        return () => {
            ignore = true;
        };
    }, [url, jwt]);

    return [data, setData];
}